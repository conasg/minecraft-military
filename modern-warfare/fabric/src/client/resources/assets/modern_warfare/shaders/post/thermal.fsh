#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D EntityMaskSampler;
uniform sampler2D TightBloomSampler;
uniform sampler2D WideBloomSampler;

// std140 layout matching ThermalPostEffect.java (2464 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = fullSize, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 ModeAndSignal;        // x = mode (0=ENVG-B, 1=Mono FPV), y = uavSignal, z = goggleVig, w = emitterCount
    vec4 SunAndSolar;          // xyz = sunDir, w = solarWashout [0..1]
    vec4 EnvTemps;             // x = ambientC, y = blastFlash [0..1], z = minDisplayC, w = maxDisplayC
    vec4 EnvFlags;             // x = haze, y = handTempC, z = irisHandMode (+4 if BlastPostEffect wrote thermal alpha), w = radiationIntensity
    vec4 EnvgParams;           // x = envgThermalOn, y = envgGain [0.1..1.0], zw = tubeRes
    vec4 Emitters[144];        // 48 volumetric aerial emitters (missile exhaust plumes & fireballs) x 3 vec4
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float VOXEL_MIN_C = -20.0;
const float VOXEL_KNEE_C = 100.0;
const float VOXEL_MAX_C = 1200.0;
const float VOXEL_KNEE_NORM = 0.65;
const float FPV_LINES = 240.0;

float ignNoise(vec2 pixelPos, float frameIdx) {
    vec2 p = pixelPos + vec2(5.588238, 5.588238) * mod(frameIdx, 64.0);
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float hash11(float x) {
    return fract(sin(x * 78.233) * 43758.5453);
}

float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

float hash31(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

vec3 reconstructRelWorldPos(vec2 uv, float rawDepth) {
    vec2 ndcXY = uv * 2.0 - 1.0;
    float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
    vec4 clip = vec4(ndcXY, ndcZ, 1.0);
    vec4 world = InvViewProj * clip;
    return world.xyz / max(abs(world.w), 1e-6);
}

float decodeVoxelTemp(float norm) {
    float t = clamp(norm, 0.0, 1.0);
    if (t <= VOXEL_KNEE_NORM) {
        return VOXEL_MIN_C + (t / VOXEL_KNEE_NORM) * (VOXEL_KNEE_C - VOXEL_MIN_C);
    }
    float u = (t - VOXEL_KNEE_NORM) / (1.0 - VOXEL_KNEE_NORM);
    return VOXEL_KNEE_C + u * u * (VOXEL_MAX_C - VOXEL_KNEE_C);
}

// Calibrated physical Celsius -> [0..1] thermal field matching thermal_bloom.fsh
float mapTempToHeat(float c) {
    if (c <= 10.0) return 0.0;
    if (c <= 20.0) return mix(0.0, 0.16, (c - 10.0) / 10.0);
    if (c <= 42.0) return mix(0.16, 0.54, (c - 20.0) / 22.0);
    if (c <= 150.0) return mix(0.54, 0.67, (c - 42.0) / 108.0);
    if (c <= 550.0) return mix(0.67, 0.88, (c - 150.0) / 400.0);
    return mix(0.88, 1.00, clamp((c - 550.0) / 500.0, 0.0, 1.0));
}

vec3 raySegmentClosest(vec3 rd, vec3 segStart, vec3 segDir, float segLen) {
    vec3 w0 = -segStart;
    float b = dot(rd, segDir);
    float d = dot(rd, w0);
    float e = dot(segDir, w0);
    float denom = max(1e-5, 1.0 - b * b);
    float s = clamp((e - b * d) / denom, 0.0, segLen);
    float t = max(0.0, b * s - d);
    return vec3(length(rd * t - (segStart + segDir * s)), s / max(segLen, 0.001), t);
}

// Ionizing radiation interference on optical / thermal electronics (gamma hits + ROIC static)
float evaluateRadiationStatic(vec2 uv, vec2 res, float timeSec, float radIntensity) {
    if (radIntensity <= 0.008) {
        return 0.0;
    }
    float aspect = res.x / max(res.y, 1.0);
    float pxScale = max(1.0, res.y / 540.0);
    float spawnProb = clamp(0.0025 + 0.046 * pow(radIntensity, 1.3), 0.0, 0.048);
    float hitMax = 0.0;

    for (int layer = 0; layer < 2; layer++) {
        float fl = float(layer);
        float shutter = floor(timeSec * 22.0 + fl * 0.5);
        vec2 gridDims = vec2(floor(26.0 * aspect), 26.0) + fl * vec2(7.0, 4.0);
        vec2 tileSize = res / gridDims;
        vec2 tileId = floor(gl_FragCoord.xy / tileSize);

        float hSpawn = hash31(vec3(tileId + fl * 113.0, shutter * 0.173));
        if (hSpawn > 1.0 - spawnProb) {
            float hX = hash31(vec3(tileId + 19.1 + fl * 41.0, shutter * 0.291));
            float hY = hash31(vec3(tileId + 53.7 + fl * 73.0, shutter * 0.317));
            float hType = hash31(vec3(tileId + 97.3 + fl * 17.0, shutter * 0.431));
            float hAng = hash31(vec3(tileId + 131.9 + fl * 29.0, shutter * 0.523));
            float hVal = hash31(vec3(tileId + 181.3 + fl * 61.0, shutter * 0.619));

            vec2 hitCenter = (tileId + vec2(0.18 + 0.64 * hX, 0.18 + 0.64 * hY)) * tileSize;
            vec2 d = (gl_FragCoord.xy - hitCenter) / pxScale;

            float mask = 0.0;
            if (hType < 0.72) {
                float r = 0.75 + 0.60 * hVal;
                mask = exp(-dot(d, d) / (r * r));
            } else {
                float angle = hAng * 6.2831853;
                vec2 dir = vec2(cos(angle), sin(angle));
                float halfLen = 1.8 + 3.4 * hVal;
                float proj = clamp(dot(d, dir), -halfLen, halfLen);
                float perpDistSq = dot(d - dir * proj, d - dir * proj);
                mask = exp(-perpDistSq / 0.48);
            }
            hitMax = max(hitMax, mask * (0.72 + 0.28 * hVal));
        }
    }

    float rowClock = floor(timeSec * 24.0);
    float rowIdx = floor(uv.y * 320.0);
    float rowRoll = hash21(vec2(rowIdx * 0.37, rowClock * 0.71));
    float rowBurst = step(1.0 - radIntensity * 0.075, rowRoll);
    float rowNoise = (hash21(vec2(floor(uv.x * 280.0), rowIdx + rowClock * 13.7)) - 0.5) * 0.24 * radIntensity;
    float elecStatic = (ignNoise(gl_FragCoord.xy, rowClock) - 0.5) * 0.065 * radIntensity;
    return hitMax + rowBurst * rowNoise + elecStatic;
}

void main() {
    bool isMonoFpv = ModeAndSignal.x > 0.5;
    float signal = clamp(ModeAndSignal.y, 0.0, 1.0);
    float degrade = 1.0 - signal;
    float goggleVig = ModeAndSignal.z;
    int emitterCount = int(ModeAndSignal.w + 0.5);
    float timeSec = ScreenTimeZ.z;

    vec3 sunDir = normalize(SunAndSolar.xyz);
    float solarWashout = SunAndSolar.w;
    float blastFlash = EnvTemps.y;
    float haze = EnvFlags.x;
    float handTempC = EnvFlags.y;
    bool hasBlastThermal = EnvFlags.z >= 3.5;
    float handMode = hasBlastThermal ? (EnvFlags.z - 4.0) : EnvFlags.z;
    float radIntensity = EnvFlags.w;
    bool envgThermalOn = EnvgParams.x > 0.5;
    float envgGain = clamp(EnvgParams.y, 0.10, 1.00);
    vec2 outRes = max(EnvgParams.zw, vec2(1.0));

    // =========================================================================
    // PATH A: ANALOG MONOCHROME B&W WHITE-HOT FLIR (FPV DRONE DOWNLINK)
    // =========================================================================
    if (isMonoFpv) {
        vec2 uv = texCoord;
        float glitchClock = floor(timeSec * 6.0);
        float glitchChance = mix(0.02, 0.60, degrade);
        if (hash11(glitchClock) > 1.0 - glitchChance) {
            vec2 cell = floor(uv * vec2(8.0, 6.0));
            if (hash21(cell + glitchClock) > 0.60) {
                vec2 jump = (vec2(hash21(cell + 1.3), hash21(cell + 2.7)) - 0.5) * mix(0.05, 0.26, degrade);
                uv = clamp(uv + jump, 0.0, 1.0);
            }
        }
        float lines = mix(FPV_LINES, FPV_LINES * 0.35, degrade * degrade);
        vec2 feedSize = vec2(lines * (ScreenTimeZ.x / max(ScreenTimeZ.y, 1.0)), lines);
        vec2 sampleUv = (floor(uv * feedSize) + 0.5) / feedSize;

        vec4 inCol = texture(InSampler, sampleUv);
        vec3 rgb = inCol.rgb;
        float lum = dot(rgb, LUMA);
        float rawDepth = texture(DepthSampler, sampleUv).r;
        bool hasSceneHit = rawDepth > 0.00001;

        vec3 rd = vec3(0.0, 0.0, -1.0);
        if (!hasSceneHit || solarWashout > 0.01 || emitterCount > 0) {
            vec3 pNear = reconstructRelWorldPos(sampleUv, 0.8);
            vec3 pFar = reconstructRelWorldPos(sampleUv, 0.1);
            rd = normalize(pFar - pNear);
        }

        vec4 entMask = texture(EntityMaskSampler, sampleUv);
        bool hasEntityPixel = hasSceneHit && (entMask.a > 0.5);
        float sig;

        if (!hasSceneHit) {
            float elev = clamp(rd.y, 0.0, 1.0);
            sig = mix(0.11, 0.03, pow(elev, 0.55)) + solarWashout * 0.12;
            if (sunDir.y > -0.10) {
                float sunDot = max(0.0, dot(rd, sunDir));
                float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - haze * 0.65);
                sig = clamp(sig + (smoothstep(0.9960, 0.9992, sunDot) * 0.95 + pow(sunDot, 22.0) * 0.55 + pow(sunDot, 4.0) * 0.22) * dayGate, 0.0, 1.0);
            }
        } else if (hasEntityPixel) {
            float entTempC = decodeVoxelTemp(entMask.r);
            sig = clamp(0.16 + mapTempToHeat(entTempC) * 0.84 + (lum - 0.42) * 0.05, 0.0, 1.0);
        } else {
            float coolBlue = clamp((rgb.b - rgb.r) * 1.35, 0.0, 1.0);
            float coolGreen = clamp((rgb.g - rgb.r) * 0.85, 0.0, 1.0);
            float shapedLum = pow(clamp(lum, 0.0, 1.0), 0.72);
            sig = mix(0.10, 0.32, shapedLum) - coolBlue * 0.09 - coolGreen * 0.04;
            sig += solarWashout * mix(0.05, 0.28, shapedLum) * (1.0 - coolBlue * 0.70);

            float warmPurity = clamp((rgb.r - rgb.b) / max(rgb.r, 0.06), 0.0, 1.0);
            float fireReflect = smoothstep(0.46, 0.82, warmPurity) * smoothstep(0.09, 0.62, rgb.r) * (1.0 - solarWashout * 0.62);
            float directFlame = smoothstep(0.62, 0.94, rgb.r) * smoothstep(0.50, 0.82, warmPurity);
            sig = max(sig, mix(sig, 0.66, fireReflect));
            sig = max(sig, mix(sig, 0.96, directFlame));
        }

        if (hasBlastThermal && inCol.a > 0.005) {
            sig = max(sig, inCol.a);
        }

        if (emitterCount > 0) {
            float sceneDist = hasSceneHit ? length(reconstructRelWorldPos(sampleUv, rawDepth)) : 900.0;
            for (int i = 0; i < 48; i++) {
                if (i >= emitterCount) break;
                int base = i * 3;
                vec4 e0 = Emitters[base];
                vec4 e1 = Emitters[base + 1];
                vec4 e2 = Emitters[base + 2];
                int shape = int(floor(e1.w + 0.001));
                float eSig = clamp(0.16 + mapTempToHeat(e0.w) * 0.84, 0.0, 1.0);

                if (shape == 1) {
                    float boundR = max(0.5, e2.w);
                    float tRay = dot(e0.xyz, rd);
                    if (tRay > -boundR && tRay < sceneDist + boundR) {
                        float normDist = length(rd * max(0.0, tRay) - e0.xyz) / boundR;
                        if (normDist < 2.1) {
                            float core = 1.0 - smoothstep(0.0, 1.0, normDist);
                            float halo = exp(-pow(normDist / 1.18, 2.0));
                            sig = max(sig, mix(sig, eSig, clamp(core * 0.92 + halo * 0.42, 0.0, 1.0)));
                        }
                    }
                } else if (shape == 2) {
                    float baseR = max(0.2, e2.x);
                    float plumeLen = max(1.0, e2.y);
                    vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
                    if (res.z > 0.1 && res.z < sceneDist + baseR * 1.5) {
                        float localR = mix(baseR, baseR * 2.4, res.y);
                        if (res.x < localR * 2.3) {
                            float radial = exp(-pow(res.x / max(0.15, localR), 2.0));
                            float axial = pow(max(0.0, 1.0 - res.y), 1.35);
                            sig = max(sig, mix(sig, eSig, clamp(radial * axial, 0.0, 1.0)));
                        }
                    }
                }
            }
        }

        vec3 tight = texture(TightBloomSampler, sampleUv).rgb;
        vec3 wide = texture(WideBloomSampler, sampleUv).rgb;
        sig += tight.b * 0.56 + wide.b * 0.46;

        if (blastFlash > 0.005) {
            sig = mix(sig, 1.0, clamp(blastFlash * 0.94, 0.0, 1.0)) + blastFlash * 0.45;
        }
        if (solarWashout > 0.01) {
            float lookSun = max(0.0, dot(rd, sunDir));
            float glare = pow(lookSun, 3.0) * solarWashout * 0.52;
            sig = mix(sig, clamp(0.26 + 0.74 * sig + glare, 0.0, 1.0), solarWashout * 0.55);
        }

        float radNoise = evaluateRadiationStatic(uv, ScreenTimeZ.xy, timeSec, radIntensity);
        sig = clamp(sig + radNoise, 0.0, 1.0);

        float grainLines = mix(170.0, 68.0, degrade);
        vec2 gcell = floor(uv * vec2(grainLines * (ScreenTimeZ.x / max(ScreenTimeZ.y, 1.0)), grainLines));
        float gframe = hash11(floor(timeSec * 24.0));
        float grain = hash21(vec2(hash21(gcell), gframe)) - 0.5;
        sig += grain * mix(0.045, 0.82, degrade);

        float scanline = 1.0 - 0.045 * sin(uv.y * FPV_LINES * 6.2831853);
        float contrast = mix(1.06, 2.5, degrade);
        sig = clamp((sig - 0.5) * contrast + 0.5, 0.0, 1.0) * scanline;
        float vig = 1.0 - smoothstep(0.56, 0.96, length(uv - 0.5));
        sig *= mix(0.78, 1.0, vig);
        fragColor = vec4(vec3(clamp(sig, 0.0, 1.0)), 1.0);
        return;
    }

    // =========================================================================
    // PATH B: MILITARY ENVG-B (AN/PSQ-42) WHITE-PHOSPHOR I2 + THERMAL OUTLINE
    // =========================================================================
    vec2 uv = texCoord;
    vec2 tubeTexel = 1.0 / outRes;

    // 1. Soft 5-tap optical sample of Minecraft's night-vision-amplified scene (authentic tube softness)
    vec4 inCol = texture(InSampler, uv);
    vec3 softRgb = inCol.rgb * 0.44;
    softRgb += texture(InSampler, clamp(uv + vec2( tubeTexel.x,  tubeTexel.y) * 0.65, 0.0, 1.0)).rgb * 0.14;
    softRgb += texture(InSampler, clamp(uv + vec2(-tubeTexel.x,  tubeTexel.y) * 0.65, 0.0, 1.0)).rgb * 0.14;
    softRgb += texture(InSampler, clamp(uv + vec2(-tubeTexel.x, -tubeTexel.y) * 0.65, 0.0, 1.0)).rgb * 0.14;
    softRgb += texture(InSampler, clamp(uv + vec2( tubeTexel.x, -tubeTexel.y) * 0.65, 0.0, 1.0)).rgb * 0.14;
    float lum = dot(softRgb, LUMA);

    float rawDepth = texture(DepthSampler, uv).r;
    float noHandDepth = texture(NoHandDepthSampler, uv).r;
    bool hasSceneHit = rawDepth > 0.00001;

    vec3 rd = vec3(0.0, 0.0, -1.0);
    if (!hasSceneHit || solarWashout > 0.01) {
        vec3 pNear = reconstructRelWorldPos(uv, 0.8);
        vec3 pFar = reconstructRelWorldPos(uv, 0.1);
        rd = normalize(pFar - pNear);
    }

    vec3 tight = texture(TightBloomSampler, uv).rgb; // r = smoothed heat, g = tight I2 bloom, b = tight hot bloom
    vec3 wide  = texture(WideBloomSampler, uv).rgb;  // r = broad heat,    g = wide I2 bloom,  b = wide hot bloom

    // 2. White-Phosphor I2 Night Vision amplification
    //    - Night/indoors/caves: bright daylight-like greyscale with clear shadow detail
    //    - Bright daytime: blindingly overexposed, blown-out white glare & heavy milky optical bloom!
    float i2Base = pow(clamp(lum * 1.18 + 0.035, 0.0, 1.0), 0.78);
    // Keep pitch-dark night sky slightly deeper than illuminated terrain so the horizon reads naturally
    if (!hasSceneHit) {
        i2Base = mix(i2Base * 0.72, i2Base, solarWashout);
    }

    // Noticeable, velvety I2 optical tube bloom around lights, fires, moon & daylight surfaces
    float i2Bloom = tight.g * 0.44 + wide.g * 0.48;
    float nvg = i2Base + i2Bloom;

    // Daytime blinding overexposure (image intensifier saturates horribly in sunlight!)
    if (solarWashout > 0.01) {
        float lookSun = max(0.0, dot(rd, sunDir));
        float sunBlaze = (pow(lookSun, 2.4) * 0.75 + smoothstep(0.985, 0.999, lookSun) * 0.90) * solarWashout;
        float dayBlowout = solarWashout * (0.48 + 0.78 * i2Base + wide.g * 0.85) + sunBlaze;
        nvg = mix(nvg, clamp(0.55 + dayBlowout, 0.0, 1.35), clamp(solarWashout * 0.92, 0.0, 1.0));
    }

    // 3. Fused Thermal Layer (ONLY when ENVG Thermal Fusion is ON via [M])
    float orangeEdge = 0.0;
    float hotHalo = 0.0;
    float pixelHeat = 0.0;

    if (envgThermalOn) {
        // Subtle contrast separation so cool surroundings step back slightly while warm objects pop lighter
        nvg *= mix(0.86, 1.0, solarWashout);

        // Pixel-exact local heat (for white-hot body lift: hot = lighter, cold = darker)
        float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
        float handNdcMin = (ScreenTimeZ.w > 0.5) ? 0.436 : 0.310;
        bool inIrisHandBand = (ndcZ >= handNdcMin) && (ndcZ <= 0.564);
        bool isFirstPersonHand = hasSceneHit && (goggleVig > 0.5) && inIrisHandBand
                && ((handMode > 1.5 && (rawDepth - noHandDepth) > 0.0005)
                    || (handMode > 0.5 && handMode < 1.5));

        if (isFirstPersonHand) {
            pixelHeat = mapTempToHeat(handTempC) * 0.80;
        } else if (hasSceneHit) {
            vec4 entMask = texture(EntityMaskSampler, uv);
            if (entMask.a > 0.5) {
                pixelHeat = mapTempToHeat(decodeVoxelTemp(entMask.r));
            } else {
                float warmPurity = clamp((inCol.r - inCol.b) / max(inCol.r, 0.06), 0.0, 1.0);
                float directFlame = smoothstep(0.60, 0.94, inCol.r) * smoothstep(0.48, 0.82, warmPurity);
                pixelHeat = directFlame * 0.94;
            }
        }
        if (hasBlastThermal && inCol.a > 0.01) {
            pixelHeat = max(pixelHeat, inCol.a);
        }

        // Smooth interior warmth lift (hot = lighter, cold = darker; charred wood stays below fire!)
        float bodyHeat = max(tight.r * 0.92, pixelHeat);
        float gainLift = mix(0.30, 0.72, envgGain);
        float warmLuma = smoothstep(0.16, 0.96, bodyHeat) * gainLift;
        // Superheated sources (fire, lava, explosions > 0.80) push to blazing white-hot
        float superHot = smoothstep(0.76, 0.98, bodyHeat) * 0.65;
        nvg = max(nvg, nvg * 0.55 + warmLuma + superHot);

        // Signature ENVG-B Smooth Thermal Edge Detection:
        // 3x3 Sobel gradient sampled on the PRE-SMOOTHED quarter-res thermal field (TightBloomSampler.r)
        // so borders are organically smooth, rounded, and NEVER trace jagged 1px lines or grass noise!
        vec2 eStep = 4.6 / max(ScreenTimeZ.xy, vec2(1.0));
        float tl = texture(TightBloomSampler, clamp(uv + vec2(-eStep.x,  eStep.y), 0.0, 1.0)).r;
        float tc = texture(TightBloomSampler, clamp(uv + vec2(     0.0,  eStep.y), 0.0, 1.0)).r;
        float tr = texture(TightBloomSampler, clamp(uv + vec2( eStep.x,  eStep.y), 0.0, 1.0)).r;
        float ml = texture(TightBloomSampler, clamp(uv + vec2(-eStep.x,      0.0), 0.0, 1.0)).r;
        float mr = texture(TightBloomSampler, clamp(uv + vec2( eStep.x,      0.0), 0.0, 1.0)).r;
        float bl = texture(TightBloomSampler, clamp(uv + vec2(-eStep.x, -eStep.y), 0.0, 1.0)).r;
        float bc = texture(TightBloomSampler, clamp(uv + vec2(     0.0, -eStep.y), 0.0, 1.0)).r;
        float br = texture(TightBloomSampler, clamp(uv + vec2( eStep.x, -eStep.y), 0.0, 1.0)).r;

        float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
        float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
        float grad = length(vec2(gx, gy));

        // Soldier thermal gain dial controls the temperature-difference threshold (Sobel grad range 0..3.6):
        //   10% gain -> only intense fire/lava/engines/blasts outline
        //   55% gain -> players, animals, drones, smoldering logs, machines, fire & blasts outline cleanly
        //  100% gain -> high sensitivity picking up faint warmth (undead, distant mobs, subtle warm edges)
        float gainCurve = pow(envgGain, 0.72);
        float edgeLo = mix(2.05, 0.10, gainCurve);
        float edgeHi = edgeLo + mix(0.75, 0.30, gainCurve);
        orangeEdge = smoothstep(edgeLo, edgeHi, grad);

        // Suppress faint outlines when washed out in blinding daylight (but keep blazing blasts/fire)
        float daySuppress = mix(1.0, 0.35, solarWashout * (1.0 - smoothstep(0.75, 0.98, bodyHeat)));
        orangeEdge *= daySuppress;

        // Fiery thermal orange halation around roaring fire, lava, rocket plumes & mushroom clouds
        hotHalo = clamp((tight.b * 0.65 + wide.b * 0.72) * mix(0.55, 1.15, envgGain), 0.0, 1.0);
    }

    // 4. Blinding prompt thermal blast flash / nuclear whiteout saturation
    if (blastFlash > 0.005) {
        nvg = mix(nvg, 1.25, clamp(blastFlash * 0.94, 0.0, 1.0)) + blastFlash * 0.45;
    }

    // 5. Authentic I2 microchannel-plate phosphor scintillation grain (stronger in shadows, organic ~30Hz)
    float grainClock = floor(timeSec * 30.0);
    float g1 = ignNoise(gl_FragCoord.xy, grainClock) - 0.5;
    float g2 = ignNoise(gl_FragCoord.xy * 0.5 + 17.3, grainClock * 0.5) - 0.5;
    float shadowWeight = mix(1.35, 0.45, clamp(nvg, 0.0, 1.0));
    float tubeGrain = (g1 * 0.095 + g2 * 0.055) * shadowWeight;
    nvg += tubeGrain;

    // 6. Ionizing radiation interference on ENVG electronics
    float radNoise = evaluateRadiationStatic(uv, outRes, timeSec, radIntensity);
    nvg = clamp(nvg + radNoise, 0.0, 1.0);

    // 7. White-Phosphor greyscale base color (subtle cool military P45 phosphor tint)
    vec3 phosphorTint = vec3(0.93, 0.97, 1.00);
    vec3 outCol = vec3(nvg) * phosphorTint;

    // 8. Composite glowing ENVG-B amber-orange thermal outline + fiery thermal halation
    if (envgThermalOn) {
        // Soft fiery orange outer bloom around fire/lava/blasts (leaves cool areas untouched)
        vec3 haloCol = vec3(1.00, 0.42, 0.05);
        outCol = clamp(outCol + haloCol * hotHalo * 0.42 * (1.0 - nvg * 0.55), 0.0, 1.0);

        if (orangeEdge > 0.005) {
            // Vivid luminous amber-orange outline (deeper burnt orange on outer fringe, bright amber at peak)
            vec3 edgeOuter = vec3(0.96, 0.30, 0.02);
            vec3 edgeCore  = vec3(1.00, 0.62, 0.10);
            vec3 edgeHot   = vec3(1.00, 0.86, 0.38);
            vec3 edgeCol = mix(edgeOuter, edgeCore, smoothstep(0.12, 0.72, orangeEdge));
            edgeCol = mix(edgeCol, edgeHot, smoothstep(0.75, 1.00, max(orangeEdge, tight.b)));

            // Slightly grainy outline edge so it feels optically fused on the phosphor screen, not vector art
            float edgeFlicker = clamp(orangeEdge + g1 * 0.08 * orangeEdge, 0.0, 1.0);
            outCol = mix(outCol, edgeCol, clamp(edgeFlicker * 0.90, 0.0, 0.94));
            outCol += edgeCore * (edgeFlicker * edgeFlicker * 0.22);
        }
    }

    // 9. Nuclear / blast whiteout & radiation gamma sparkles push straight to blinding white
    if (blastFlash > 0.30) {
        outCol = mix(outCol, vec3(1.0, 0.99, 0.97), smoothstep(0.30, 0.90, blastFlash));
    }
    if (radNoise > 0.32) {
        outCol = mix(outCol, vec3(1.0), clamp((radNoise - 0.32) * 1.45, 0.0, 0.94));
    }

    // 10. Binocular ENVG-B optical tube vignette (soft dark optical border)
    if (goggleVig > 0.5) {
        vec2 d = (uv - 0.5) * vec2(1.12, 1.04);
        float r = length(d);
        float vig = 1.0 - smoothstep(0.45, 0.80, r);
        outCol *= mix(0.28, 1.0, vig);
    }

    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
