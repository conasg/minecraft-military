#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D EntityMaskSampler;
uniform sampler2D LwirSmoothSampler;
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
    vec4 EnvgParams;           // x = envgMode (0=Outline,1=W-Hot,2=B-Hot,3=NVG), y = envgGain [0.1..1.0], zw = lwirRes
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

// DPI-independent ionizing radiation interference on optical / thermal electronics
float evaluateRadiationStatic(vec2 uv, float timeSec, float radIntensity) {
    if (radIntensity <= 0.008) {
        return 0.0;
    }
    float aspect = ScreenTimeZ.x / max(ScreenTimeZ.y, 1.0);
    vec2 virtRes = vec2(720.0 * aspect, 720.0);
    vec2 virtPos = uv * virtRes;
    float spawnProb = clamp(0.0025 + 0.046 * pow(radIntensity, 1.3), 0.0, 0.048);
    float hitMax = 0.0;

    for (int layer = 0; layer < 2; layer++) {
        float fl = float(layer);
        float shutter = floor(timeSec * 22.0 + fl * 0.5);
        vec2 gridDims = vec2(floor(26.0 * aspect), 26.0) + fl * vec2(7.0, 4.0);
        vec2 tileSize = virtRes / gridDims;
        vec2 tileId = floor(virtPos / tileSize);

        float hSpawn = hash31(vec3(tileId + fl * 113.0, shutter * 0.173));
        if (hSpawn > 1.0 - spawnProb) {
            float hX = hash31(vec3(tileId + 19.1 + fl * 41.0, shutter * 0.291));
            float hY = hash31(vec3(tileId + 53.7 + fl * 73.0, shutter * 0.317));
            float hType = hash31(vec3(tileId + 97.3 + fl * 17.0, shutter * 0.431));
            float hAng = hash31(vec3(tileId + 131.9 + fl * 29.0, shutter * 0.523));
            float hVal = hash31(vec3(tileId + 181.3 + fl * 61.0, shutter * 0.619));

            vec2 hitCenter = (tileId + vec2(0.18 + 0.64 * hX, 0.18 + 0.64 * hY)) * tileSize;
            vec2 d = virtPos - hitCenter;

            float mask = 0.0;
            if (hType < 0.72) {
                float r = 0.90 + 0.75 * hVal;
                mask = exp(-dot(d, d) / (r * r));
            } else {
                float angle = hAng * 6.2831853;
                vec2 dir = vec2(cos(angle), sin(angle));
                float halfLen = 2.0 + 3.8 * hVal;
                float proj = clamp(dot(d, dir), -halfLen, halfLen);
                float perpDistSq = dot(d - dir * proj, d - dir * proj);
                mask = exp(-perpDistSq / 0.55);
            }
            hitMax = max(hitMax, mask * (0.72 + 0.28 * hVal));
        }
    }

    float rowClock = floor(timeSec * 24.0);
    float rowIdx = floor(uv.y * 320.0);
    float rowRoll = hash21(vec2(rowIdx * 0.37, rowClock * 0.71));
    float rowBurst = step(1.0 - radIntensity * 0.075, rowRoll);
    float rowNoise = (hash21(vec2(floor(uv.x * 280.0), rowIdx + rowClock * 13.7)) - 0.5) * 0.24 * radIntensity;
    float elecStatic = (ignNoise(virtPos, rowClock) - 0.5) * 0.065 * radIntensity;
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
    int envgMode = int(EnvgParams.x + 0.5); // 0=Outline, 1=White-Hot, 2=Black-Hot, 3=NVG Only
    float envgGain = clamp(EnvgParams.y, 0.10, 1.00);
    vec2 lwirRes = max(EnvgParams.zw, vec2(1.0));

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

        float radNoise = evaluateRadiationStatic(uv, timeSec, radIntensity);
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
    // PATH B: MILITARY ENVG-B (AN/PSQ-42) — P45 WHITE PHOSPHOR I2 + 640x480 LWIR
    // =========================================================================
    vec2 uv = texCoord;
    vec2 lwirStep = 1.0 / lwirRes;

    // 1. Sample analog P45 I2 image-intensifier scene (gentle 5-tap optical softness)
    vec4 inCol = texture(InSampler, uv);
    vec2 i2Step = 0.45 / max(ScreenTimeZ.xy, vec2(1.0));
    vec3 softRgb = inCol.rgb * 0.52;
    softRgb += texture(InSampler, clamp(uv + vec2( i2Step.x,  i2Step.y), 0.0, 1.0)).rgb * 0.12;
    softRgb += texture(InSampler, clamp(uv + vec2(-i2Step.x,  i2Step.y), 0.0, 1.0)).rgb * 0.12;
    softRgb += texture(InSampler, clamp(uv + vec2(-i2Step.x, -i2Step.y), 0.0, 1.0)).rgb * 0.12;
    softRgb += texture(InSampler, clamp(uv + vec2( i2Step.x, -i2Step.y), 0.0, 1.0)).rgb * 0.12;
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

    float lwirHeat = texture(LwirSmoothSampler, uv).r; // tight 0.85-px smoothed 640x380 LWIR field
    vec3 tight = texture(TightBloomSampler, uv).rgb;   // g = tight I2 bloom, b = tight fiery halation
    vec3 wide  = texture(WideBloomSampler, uv).rgb;    // g = wide I2 bloom,  b = wide fiery halation

    // 2. Gen 3 P45 White-Phosphor Image Intensifier base
    //    Rich, readable high-contrast greyscale (0.14..0.64 on cool night terrain) so hot thermal
    //    signatures and bright lights have abundant headroom (0.68..1.00) to pop unmistakably bright!
    float i2Base = pow(clamp(lum * 0.94 + 0.025, 0.0, 1.0), 0.84) * 0.68;
    if (!hasSceneHit) {
        i2Base = mix(i2Base * 0.65, i2Base, solarWashout);
    }

    // Velvety I2 optical tube bloom around bright lights, fires, lamps & daylight glare
    float i2Bloom = tight.g * 0.42 + wide.g * 0.48;
    float nvg = i2Base + i2Bloom;

    // Blinding daytime sunlight overexposure (uncapped Gen 3 tubes saturate badly in daylight)
    if (solarWashout > 0.01) {
        float lookSun = max(0.0, dot(rd, sunDir));
        float sunBlaze = (pow(lookSun, 2.4) * 0.78 + smoothstep(0.985, 0.999, lookSun) * 0.92) * solarWashout;
        float dayBlowout = solarWashout * (0.48 + 0.82 * i2Base + wide.g * 0.88) + sunBlaze;
        nvg = mix(nvg, clamp(0.56 + dayBlowout, 0.0, 1.35), clamp(solarWashout * 0.92, 0.0, 1.0));
    }

    // 3. Fused 640x480 LWIR Thermal Channel (modes 0=Outline, 1=White-Hot, 2=Black-Hot; 3=NVG Only)
    float orangeEdge = 0.0;
    float hotHalo = 0.0;

    // Real ENVG-B LWIR channel sits inside the inner ~82% of the 40-deg I2 binocular tube
    vec2 vigD = (uv - 0.5) * vec2(1.12, 1.04);
    float radialR = length(vigD);
    float lwirFovMask = 1.0 - smoothstep(0.64, 0.76, radialR);

    if (envgMode != 3) {
        // Slightly pull back cool I2 background so warm/hot targets pop cleanly
        float bgScale = (envgMode == 1 || envgMode == 2) ? 0.76 : 0.86;
        nvg *= mix(bgScale, 1.0, solarWashout);

        // Local pixel-exact heat (entities, hot blocks, flames, volumetric Overpressure blasts)
        float pixelHeat = 0.0;
        float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
        float handNdcMin = (ScreenTimeZ.w > 0.5) ? 0.436 : 0.310;
        bool inIrisHandBand = (ndcZ >= handNdcMin) && (ndcZ <= 0.564);
        bool isFirstPersonHand = hasSceneHit && (goggleVig > 0.5) && inIrisHandBand
                && ((handMode > 1.5 && (rawDepth - noHandDepth) > 0.0005)
                    || (handMode > 0.5 && handMode < 1.5));

        if (isFirstPersonHand) {
            pixelHeat = mapTempToHeat(handTempC) * 0.82;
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

        // Combine crisp pixel heat with tight smoothed LWIR heat (captures missile exhaust & tiny embers)
        float bodyHeat = max(pixelHeat, lwirHeat * 0.90) * lwirFovMask;

        // Gain-driven thermal intensity (10% = subtle warmth, 55% = clearly bright white, 100% = blazing white!)
        float heatLo = mix(0.42, 0.06, envgGain);
        float heatHi = mix(0.88, 0.38, envgGain);
        float heatResp = smoothstep(heatLo, heatHi, bodyHeat);
        float thermalStrength = clamp(heatResp * mix(0.55, 1.00, envgGain), 0.0, 1.0);
        // Superheated sources (fire, lava, explosions > 0.78) ALWAYS reach peak thermal polarity
        float superHot = smoothstep(0.76, 0.94, bodyHeat);
        float fusedMask = max(thermalStrength, superHot);

        // Compute White-Hot thermal fusion first; BLACK-HOT (mode 2) cleanly inverts the entire polarity
        // (cool sky & terrain become bright silvery-white; hot targets snap to stark jet-black!)
        float warmCap = mix(0.76, 0.96, envgGain);
        float peakWhite = mix(warmCap, 1.00, superHot);
        float fillWeight = (envgMode == 1 || envgMode == 2) ? 1.00 : 0.94;
        nvg = max(nvg, mix(nvg, peakWhite, clamp(fusedMask * fillWeight, 0.0, 1.0)));

        if (envgMode == 2) {
            // Add fiery thermal bloom before inverting so blazing fire/explosions cast dark thermal halos
            float darkBloom = (tight.b * 0.45 + wide.b * 0.38) * lwirFovMask;
            float inverted = 1.0 - clamp(nvg + darkBloom, 0.0, 1.0);
            // Gently compress brightest empty sky (0.94 -> 0.86) for comfortable viewing, keep hot = jet black
            nvg = mix(inverted * 0.92, clamp(0.68 + solarWashout * 0.45, 0.0, 1.25), solarWashout * 0.78);
        }

        // Crisp, Constant-Thickness, Foreground-Hugging ENVG-B Orange Edge Detection (OUTLINE mode only)
        // Computed on the fixed 676x380 microbolometer so an object 1m away and 80m away share the
        // exact same goggle-space outline thickness, thickness never bloats past ~50% gain, and
        // tiny indistinct distant blobs drop their outlines to stay clean white-hot pinpoints.
        if (envgMode == 0) {
            float tl = texture(LwirSmoothSampler, clamp(uv + vec2(-lwirStep.x,  lwirStep.y), 0.0, 1.0)).r;
            float tc = texture(LwirSmoothSampler, clamp(uv + vec2(        0.0,  lwirStep.y), 0.0, 1.0)).r;
            float tr = texture(LwirSmoothSampler, clamp(uv + vec2( lwirStep.x,  lwirStep.y), 0.0, 1.0)).r;
            float ml = texture(LwirSmoothSampler, clamp(uv + vec2(-lwirStep.x,         0.0), 0.0, 1.0)).r;
            float mc = lwirHeat;
            float mr = texture(LwirSmoothSampler, clamp(uv + vec2( lwirStep.x,         0.0), 0.0, 1.0)).r;
            float bl = texture(LwirSmoothSampler, clamp(uv + vec2(-lwirStep.x, -lwirStep.y), 0.0, 1.0)).r;
            float bc = texture(LwirSmoothSampler, clamp(uv + vec2(        0.0, -lwirStep.y), 0.0, 1.0)).r;
            float br = texture(LwirSmoothSampler, clamp(uv + vec2( lwirStep.x, -lwirStep.y), 0.0, 1.0)).r;

            float gx = -tl - 2.0 * ml - bl + tr + 2.0 * mr + br;
            float gy = -tl - 2.0 * tc - tr + bl + 2.0 * bc + br;
            float grad = length(vec2(gx, gy));

            float localPeak = max(mc, max(max(max(tl, tc), max(tr, ml)), max(max(mr, bl), max(bc, br))));

            // Normalized relative gradient keeps outline thickness 100% constant across gain & temperature
            float relGrad = grad / max(localPeak, 0.14);
            float contour = pow(smoothstep(1.35, 2.20, relGrad), 1.25);

            // Foreground hug: 0 on cold background, full 1.0 right on the warm object's foreground silhouette
            float fgHug = smoothstep(0.24, 0.50, mc / max(localPeak, 0.05));

            // Resolvable-target filter: suppress outlines on tiny indistinct 1-3 px distant blobs
            float areaRatio = tight.r / max(localPeak, 0.14);
            float resolvable = smoothstep(0.075, 0.20, areaRatio);

            // Gain controls which warm targets cross the outline threshold (NOT line thickness!):
            //   10-20% -> fire, lava, torches, blasts & smoldering logs
            //   40%+   -> full bright crisp glowing orange outlines on living players/animals & warm targets
            //   80-100%-> picks up faint warmth (undead, distant subtle warmth)
            float heatThresh = mix(0.78, 0.06, pow(envgGain, 0.55));
            float heatGate = smoothstep(heatThresh, heatThresh + 0.11, localPeak);

            float daySuppress = mix(1.0, 0.35, solarWashout * (1.0 - superHot));
            orangeEdge = contour * fgHug * resolvable * heatGate * daySuppress * lwirFovMask;

            // Subtle fiery thermal halation around roaring fire, lava, rocket plumes & mushroom clouds
            hotHalo = clamp((tight.b * 0.45 + wide.b * 0.55) * mix(0.50, 0.95, envgGain), 0.0, 1.0) * lwirFovMask;
        }
    }

    // 4. Blinding prompt blast flash / nuclear whiteout saturation
    if (blastFlash > 0.005) {
        nvg = mix(nvg, 1.25, clamp(blastFlash * 0.94, 0.0, 1.0)) + blastFlash * 0.45;
    }

    // 5. Authentic Gen 3 microchannel-plate phosphor scintillation grain (~30 Hz, stronger in shadows)
    float grainClock = floor(timeSec * 30.0);
    float g1 = ignNoise(gl_FragCoord.xy, grainClock) - 0.5;
    float g2 = ignNoise(gl_FragCoord.xy * 0.5 + 17.3, grainClock * 0.5) - 0.5;
    float shadowWeight = mix(1.30, 0.42, clamp(nvg, 0.0, 1.0));
    nvg += (g1 * 0.088 + g2 * 0.048) * shadowWeight;

    // 6. Ionizing radiation interference on ENVG electronics
    float radNoise = evaluateRadiationStatic(uv, timeSec, radIntensity);
    nvg = clamp(nvg + radNoise, 0.0, 1.0);

    // 7. P45 White-Phosphor greyscale base color (authentic subtle cool blue-white phosphor)
    vec3 phosphorTint = vec3(0.92, 0.97, 1.00);
    vec3 outCol = vec3(nvg) * phosphorTint;

    // 8. Composite crisp foreground-hugging ENVG-B amber-orange thermal outline (OUTLINE mode)
    if (envgMode == 0) {
        // Subtle fiery orange outer bloom around roaring fire/lava/explosions
        vec3 haloCol = vec3(1.00, 0.40, 0.04);
        outCol = clamp(outCol + haloCol * hotHalo * 0.34 * (1.0 - nvg * 0.50), 0.0, 1.0);

        if (orangeEdge > 0.004) {
            vec3 edgeOuter = vec3(0.98, 0.34, 0.02);
            vec3 edgeCore  = vec3(1.00, 0.62, 0.08);
            vec3 edgeHot   = vec3(1.00, 0.86, 0.34);
            vec3 edgeCol = mix(edgeOuter, edgeCore, smoothstep(0.15, 0.72, orangeEdge));
            edgeCol = mix(edgeCol, edgeHot, smoothstep(0.72, 1.00, max(orangeEdge, tight.b)));

            float lineAlpha = clamp(orangeEdge * (0.94 + g1 * 0.06), 0.0, 0.96);
            outCol = mix(outCol, edgeCol, lineAlpha);
            outCol += edgeCore * (orangeEdge * orangeEdge * 0.20);
        }
    }

    // 9. Nuclear / blast whiteout & radiation gamma sparkles push straight to blinding white
    if (blastFlash > 0.30) {
        outCol = mix(outCol, vec3(1.0, 0.99, 0.97), smoothstep(0.30, 0.90, blastFlash));
    }
    if (radNoise > 0.32) {
        outCol = mix(outCol, vec3(1.0), clamp((radNoise - 0.32) * 1.45, 0.0, 0.94));
    }

    // 10. Binocular ENVG-B optical tube vignette (40-deg optical boundary)
    if (goggleVig > 0.5) {
        float vig = 1.0 - smoothstep(0.46, 0.80, radialR);
        outCol *= mix(0.24, 1.0, vig);
    }

    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
