#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D EntityMaskSampler;
uniform sampler2D BloomSampler;

// std140 layout matching ThermalPostEffect.java (2448 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = fullSize, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 ModeAndSignal;        // x = mode (0=Ironbow, 1=Mono FPV), y = uavSignal, z = goggleVig, w = emitterCount
    vec4 SunAndSolar;          // xyz = sunDir, w = solarWashout [0..1]
    vec4 EnvTemps;             // x = ambientC, y = skyTempC, z = minDisplayC, w = maxDisplayC
    vec4 EnvFlags;             // x = haze, y = handTempC, z = irisHandMode, w = radiationIntensity
    vec4 Emitters[144];        // 48 volumetric aerial emitters (explosions & rocket exhaust plumes) x 3 vec4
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

float normalizeDisplayTemp(float celsius, float minC, float maxC) {
    float span = max(4.0, maxC - minC);
    float raw = (celsius - minC) / span;
    if (raw <= 0.0) {
        return 0.0;
    }
    if (raw <= 0.85) {
        return raw;
    }
    float excess = raw - 0.85;
    return 0.85 + 0.15 * (1.0 - exp(-excess * 3.5));
}

// 7-stop calibrated FLIR Ironbow palette matching ThermalPalette.java
vec3 sampleIronbow(float t) {
    float u = clamp(t, 0.0, 1.0);
    vec3 c0 = vec3(0.01, 0.01, 0.05);
    vec3 c1 = vec3(0.09, 0.04, 0.36);
    vec3 c2 = vec3(0.45, 0.06, 0.56);
    vec3 c3 = vec3(0.79, 0.14, 0.25);
    vec3 c4 = vec3(0.96, 0.48, 0.05);
    vec3 c5 = vec3(1.00, 0.88, 0.26);
    vec3 c6 = vec3(1.00, 1.00, 0.98);

    if (u < 0.18) return mix(c0, c1, u / 0.18);
    if (u < 0.36) return mix(c1, c2, (u - 0.18) / 0.18);
    if (u < 0.54) return mix(c2, c3, (u - 0.36) / 0.18);
    if (u < 0.72) return mix(c3, c4, (u - 0.54) / 0.18);
    if (u < 0.88) return mix(c4, c5, (u - 0.72) / 0.16);
    return mix(c5, c6, (u - 0.88) / 0.12);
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

// Ionizing radiation interference on thermal sensor electronics (gamma hits + subtle ROIC row static)
float evaluateRadiationStatic(vec2 uv, float timeSec, float radIntensity) {
    if (radIntensity <= 0.008) {
        return 0.0;
    }
    vec2 res = max(ScreenTimeZ.xy, vec2(1.0));
    float aspect = res.x / res.y;
    float pxScale = max(1.0, res.y / 1080.0);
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
    float rowIdx = floor(uv.y * 360.0);
    float rowRoll = hash21(vec2(rowIdx * 0.37, rowClock * 0.71));
    float rowBurst = step(1.0 - radIntensity * 0.075, rowRoll);
    float rowNoise = (hash21(vec2(floor(uv.x * 320.0), rowIdx + rowClock * 13.7)) - 0.5) * 0.24 * radIntensity;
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
    float minDisplayC = EnvTemps.z;
    float maxDisplayC = EnvTemps.w;
    float haze = EnvFlags.x;
    float handTempC = EnvFlags.y;
    float handMode = EnvFlags.z;
    float radIntensity = EnvFlags.w;

    vec2 uv = texCoord;
    vec2 sampleUv = uv;

    // Analog FPV downlink: transient blocky datamosh + 240-line analog quantization
    if (isMonoFpv) {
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
        sampleUv = (floor(uv * feedSize) + 0.5) / feedSize;
    }

    // 1. Sample Minecraft's already anti-aliased, TAA-smoothed color frame directly (zero outline crawl!)
    vec3 rgb = texture(InSampler, sampleUv).rgb;
    float lum = dot(rgb, LUMA);
    float rawDepth = texture(DepthSampler, sampleUv).r;
    float noHandDepth = texture(NoHandDepthSampler, sampleUv).r;
    bool hasSceneHit = rawDepth > 0.00001;

    // View ray (only needed for sky sun alignment, daytime sun glare, or active aerial explosion plumes)
    vec3 rd = vec3(0.0, 0.0, -1.0);
    if (!hasSceneHit || solarWashout > 0.01 || emitterCount > 0) {
        vec3 pNear = reconstructRelWorldPos(sampleUv, 0.8);
        vec3 pFar = reconstructRelWorldPos(sampleUv, 0.1);
        rd = normalize(pFar - pNear);
    }

    // Pixel-exact Iris first-person hand check (depthtex2 + exact HandRenderer depth band)
    float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
    float handNdcMin = (ScreenTimeZ.w > 0.5) ? 0.436 : 0.310;
    bool inIrisHandBand = (ndcZ >= handNdcMin) && (ndcZ <= 0.564);
    bool isFirstPersonHand = hasSceneHit && (goggleVig > 0.5) && inIrisHandBand
            && ((handMode > 1.5 && (rawDepth - noHandDepth) > 0.0005)
                || (handMode > 0.5 && handMode < 1.5));

    vec4 entMask = texture(EntityMaskSampler, sampleUv);
    bool hasEntityPixel = hasSceneHit && (entMask.a > 0.5);

    // 2. Clean two-layer thermal signal:
    //    - Base world comes directly from InSampler (silky smooth, zero voxel seams, natural fire reflections!)
    //    - Entities, hot machines, first-person hands & aerial plumes layer pixel-exact on top
    float sig;

    if (!hasSceneHit) {
        // Cool sky gradient (near-black navy at zenith, slightly warmer at horizon)
        float elev = clamp(rd.y, 0.0, 1.0);
        float skyBase = mix(0.11, 0.03, pow(elev, 0.55)) + solarWashout * 0.10;
        sig = skyBase;
        // Direct daytime sun disc & horizon glow centered dead-on Minecraft's real sun (Z = 0)
        if (sunDir.y > -0.10) {
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - haze * 0.65);
            float sunDisc = smoothstep(0.9960, 0.9992, sunDot) * 0.95;
            float sunGlow = (pow(sunDot, 22.0) * 0.55 + pow(sunDot, 4.0) * 0.22) * dayGate;
            sig = clamp(sig + (sunDisc + sunGlow) * dayGate, 0.0, 1.0);
        }
    } else if (isFirstPersonHand) {
        float handSig = normalizeDisplayTemp(handTempC, minDisplayC, maxDisplayC);
        sig = clamp(handSig + (lum - 0.45) * 0.07, 0.0, 1.0);
    } else if (hasEntityPixel) {
        // Pixel-exact 3D living entities, players, drones, missiles & running industrial machines
        float entTempC = decodeVoxelTemp(entMask.r);
        float entSig = normalizeDisplayTemp(entTempC, minDisplayC, maxDisplayC);
        // Subtle luminance shading from the rendered model preserves authentic 3D form
        sig = clamp(entSig + (lum - 0.42) * 0.06, 0.0, 1.0);
    } else {
        // Rendered world base: smooth, zero-crawl, consistent from 0 to 1000+ blocks
        float coolBlue = clamp((rgb.b - rgb.r) * 1.35, 0.0, 1.0);
        float coolGreen = clamp((rgb.g - rgb.r) * 0.85, 0.0, 1.0);
        float shapedLum = pow(clamp(lum, 0.0, 1.0), 0.72);

        // Cool terrain sits cleanly in deep indigo -> violet-magenta; sunlit ground warms smoothly in daytime
        sig = mix(0.11, 0.34, shapedLum) - coolBlue * 0.10 - coolGreen * 0.04;
        sig += solarWashout * mix(0.04, 0.24, shapedLum) * (1.0 - coolBlue * 0.75);

        // Natural fire, lava, torches, campfires AND their smooth reflected firelight on trunks/ground/water!
        float warmPurity = clamp((rgb.r - rgb.b) / max(rgb.r, 0.06), 0.0, 1.0);
        float fireReflect = smoothstep(0.46, 0.82, warmPurity)
                * smoothstep(0.09, 0.62, rgb.r)
                * (1.0 - solarWashout * 0.62);
        float directFlame = smoothstep(0.62, 0.94, rgb.r) * smoothstep(0.50, 0.82, warmPurity);

        sig = max(sig, mix(sig, 0.70, fireReflect));
        sig = max(sig, mix(sig, 0.98, directFlame));
    }

    // 3. Active volumetric explosions (fireball, mushroom cap & rising stem) and rocket exhaust plumes
    if (emitterCount > 0) {
        float sceneDist = hasSceneHit ? length(reconstructRelWorldPos(sampleUv, rawDepth)) : 900.0;
        for (int i = 0; i < 48; i++) {
            if (i >= emitterCount) break;
            int base = i * 3;
            vec4 e0 = Emitters[base];
            vec4 e1 = Emitters[base + 1];
            vec4 e2 = Emitters[base + 2];

            int shape = int(floor(e1.w + 0.001));
            float eSig = normalizeDisplayTemp(e0.w, minDisplayC, maxDisplayC);

            if (shape == 1) {
                float boundR = max(0.5, e2.w);
                float tRay = dot(e0.xyz, rd);
                if (tRay > -boundR && tRay < sceneDist + boundR) {
                    vec3 delta = rd * max(0.0, tRay) - e0.xyz;
                    float rx = e2.x > 0.1 ? e2.x : boundR;
                    float ry = e2.y > 0.1 ? e2.y : boundR;
                    float normDist = length(vec3(delta.x / rx, delta.y / ry, delta.z / rx));
                    if (normDist < 2.1) {
                        float core = 1.0 - smoothstep(0.0, 1.0, normDist);
                        float halo = exp(-pow(normDist / 1.18, 2.0));
                        sig = max(sig, mix(sig, eSig, clamp(core * 0.92 + halo * 0.42, 0.0, 1.0)));
                    }
                }
            } else if (shape == 2) {
                float baseR = max(0.2, e2.x);
                float plumeLen = max(1.0, e2.y);
                bool isStem = e2.z > 0.5;
                vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
                if (res.z > 0.1 && res.z < sceneDist + baseR * 1.5) {
                    float localR = isStem ? mix(baseR * 1.15, baseR * 1.55, res.y) : mix(baseR, baseR * 2.4, res.y);
                    if (res.x < localR * 2.3) {
                        float radial = exp(-pow(res.x / max(0.15, localR), 2.0));
                        float axial = isStem
                                ? (smoothstep(0.0, 0.10, res.y) * smoothstep(1.08, 0.80, res.y))
                                : pow(max(0.0, 1.0 - res.y), 1.35);
                        sig = max(sig, mix(sig, eSig, clamp(radial * axial, 0.0, 1.0)));
                    }
                }
            }
        }
    }

    // 4. Add soft quarter-res optical IR bloom around superheated sources (dissolves sharp flame cutouts!)
    float hotBloom = texture(BloomSampler, sampleUv).r;
    sig += hotBloom * (isMonoFpv ? 0.62 : 0.56);

    // 5. Daytime solar washout & lens glare centered on the sun
    if (solarWashout > 0.01) {
        float lookSun = max(0.0, dot(rd, sunDir));
        float glare = pow(lookSun, 3.0) * solarWashout * 0.48;
        sig = mix(sig, clamp(0.24 + 0.76 * sig + glare, 0.0, 1.0), solarWashout * 0.52);
    }

    // 6. Ionizing radiation interference on thermal electronics
    float radNoise = evaluateRadiationStatic(uv, timeSec, radIntensity);
    sig = clamp(sig + radNoise, 0.0, 1.0);

    // 7. Monochrome Analog FPV Drone Feed (B&W White-Hot)
    if (isMonoFpv) {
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

    // 8. Color FLIR Ironbow Goggles (rock-solid, crisp, zero foreground grain + smooth corner vignette)
    vec3 outCol = sampleIronbow(sig);
    if (radNoise > 0.35) {
        outCol = mix(outCol, vec3(1.0), clamp((radNoise - 0.35) * 1.4, 0.0, 0.92));
    }
    if (goggleVig > 0.5) {
        vec2 d = (uv - 0.5) * vec2(1.15, 1.05);
        float vig = 1.0 - smoothstep(0.46, 0.82, length(d));
        outCol *= mix(0.42, 1.0, vig);
    }
    fragColor = vec4(outCol, 1.0);
}
