#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D VoxelSampler;
uniform sampler2D EntityMaskSampler;

// std140 layout matching ThermalPostEffect.java (2480 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = sensorSize, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 ModeAndSignal;        // x = mode, y = uavSignal, z = goggleVig, w = emitterCount
    vec4 CamPosAndPad;         // xyz = camPos
    vec4 GridOriginAndSize;    // xyz = voxelOrigin, w = 64.0
    vec4 SunAndSolar;          // xyz = sunDir, w = solarWashout [0..1]
    vec4 EnvTemps;             // x = ambientC, y = skyTempC, z = minDisplayC, w = maxDisplayC
    vec4 EnvSolarHaze;         // x = solarHeatBoostC, y = atmosphericHaze, z = firstPersonHandTempC, w = irisHandMode
    vec4 Emitters[144];        // 48 volumetric aerial emitters (explosions & rocket exhaust plumes) x 3 vec4
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float VOXEL_MIN_C = -20.0;
const float VOXEL_KNEE_C = 100.0;
const float VOXEL_MAX_C = 1200.0;
const float VOXEL_KNEE_NORM = 0.65;
const float GRID_X = 64.0;
const float GRID_Y = 32.0;
const float GRID_Z = 64.0;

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

// Samples the 64x32x64 1-block-exact thermal voxel atlas packed into a 64x2048 2D texture
bool sampleVoxelThermal(vec3 worldPos, out vec4 outVoxel) {
    vec3 local = floor(worldPos) - GridOriginAndSize.xyz;
    if (local.x < 0.0 || local.x >= GRID_X
            || local.y < 0.0 || local.y >= GRID_Y
            || local.z < 0.0 || local.z >= GRID_Z) {
        outVoxel = vec4(0.0);
        return false;
    }
    float u = (local.x + 0.5) / GRID_X;
    float v = (local.y * GRID_Z + local.z + 0.5) / (GRID_Y * GRID_Z);
    outVoxel = texture(VoxelSampler, vec2(u, v));
    return true;
}

// Distance from camera ray (origin=0, dir=rd) to a segment [a, a + dir * len], returning (perpDist, alongFrac, rayT)
vec3 raySegmentClosest(vec3 rd, vec3 segStart, vec3 segDir, float segLen) {
    vec3 w0 = -segStart;
    float a = 1.0;
    float b = dot(rd, segDir);
    float c = 1.0;
    float d = dot(rd, w0);
    float e = dot(segDir, w0);
    float denom = max(1e-5, a * c - b * b);

    float s = clamp((a * e - b * d) / denom, 0.0, segLen);
    float t = max(0.0, b * s - d);
    vec3 pRay = rd * t;
    vec3 pSeg = segStart + segDir * s;
    return vec3(length(pRay - pSeg), s / max(segLen, 0.001), t);
}

vec2 evaluateSample(vec2 suv, vec3 surfN, float normalConf, vec3 sunDir, int emitterCount) {
    float rawDepth = texture(DepthSampler, suv).r;
    float noHandDepth = texture(NoHandDepthSampler, suv).r;
    bool hasSceneHit = rawDepth > 0.00001;
    vec3 pNear = reconstructRelWorldPos(suv, 0.8);
    vec3 pFar = reconstructRelWorldPos(suv, 0.1);
    vec3 rd = normalize(pFar - pNear);
    vec3 hitRel = hasSceneHit ? reconstructRelWorldPos(suv, rawDepth) : (rd * 900.0);
    float sceneDist = hasSceneHit ? length(hitRel) : 900.0;

    vec3 sceneRgb = texture(InSampler, suv).rgb;
    float sceneLum = dot(sceneRgb, LUMA);

    float ambientC = EnvTemps.x;
    float skyTempC = EnvTemps.y;
    float minDisplayC = EnvTemps.z;
    float maxDisplayC = EnvTemps.w;
    float solarHeatBoostC = EnvSolarHaze.x;
    float haze = EnvSolarHaze.y;
    float handTempC = EnvSolarHaze.z;
    float handMode = EnvSolarHaze.w;

    float tempC;
    float bloomSrc = 0.0;

    vec4 entMask = texture(EntityMaskSampler, suv);
    bool hasEntityPixel = hasSceneHit && (entMask.a > 0.5);

    // Iris HandRenderer compresses first-person hands via m22=0.125, m32=0.4375:
    //   isZZeroToOne=1 (Vulkan/Metal): ndcZ in [0.4375, 0.5625]
    //   isZZeroToOne=0 (OpenGL):       ndcZ in [0.3125, 0.5625]
    float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
    float handNdcMin = (ScreenTimeZ.w > 0.5) ? 0.436 : 0.310;
    bool inIrisHandBand = (ndcZ >= handNdcMin) && (ndcZ <= 0.564);
    bool isFirstPersonHand = hasSceneHit && (ModeAndSignal.z > 0.5) && inIrisHandBand
            && ((handMode > 1.5 && (rawDepth - noHandDepth) > 0.0005)
                || (handMode > 0.5 && handMode < 1.5));

    if (!hasSceneHit) {
        // Clear sky: cool at zenith, slightly warmer toward horizon
        float elev = clamp(rd.y, 0.0, 1.0);
        tempC = mix(skyTempC + 10.0, skyTempC, pow(elev, 0.55));
        // Direct daytime sun disc & optical glare
        if (sunDir.y > -0.08) {
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.08, 0.15, sunDir.y) * (1.0 - haze * 0.65);
            float sunDisc = smoothstep(0.9965, 0.9992, sunDot) * 950.0;
            float sunGlow = (pow(sunDot, 22.0) * 190.0 + pow(sunDot, 4.0) * 34.0) * dayGate;
            tempC += (sunDisc + sunGlow) * dayGate;
            bloomSrc += (smoothstep(0.994, 0.999, sunDot) * 1.0 + pow(sunDot, 16.0) * 0.45) * dayGate;
        }
    } else if (isFirstPersonHand) {
        float normalShade = (surfN.y * 1.1 + dot(surfN, vec3(0.4, 0.7, -0.5)) * 0.9) * normalConf;
        tempC = handTempC + normalShade + (sceneLum - 0.45) * 2.0;
        if (handTempC > 120.0) {
            bloomSrc += smoothstep(120.0, 500.0, handTempC) * 0.85;
        }
    } else if (hasEntityPixel) {
        float entTempC = decodeVoxelTemp(entMask.r);
        float entGlow = entMask.g;
        float facingCam = normalConf > 0.1 ? max(0.0, dot(surfN, -rd)) : 0.75;
        float bodyShade = (facingCam - 0.55) * 3.0 + (sceneLum - 0.42) * 1.2;
        tempC = entTempC + bodyShade;
        // Subtle warmth on living bodies; strong real bloom only on fiery/blazing entities
        if (entTempC > 140.0) {
            bloomSrc += max(0.35, entGlow * 0.95);
        } else if (entTempC > 32.0) {
            bloomSrc += 0.04;
        }
    } else {
        vec3 worldPos = CamPosAndPad.xyz + hitRel;
        vec3 samplePos = normalConf > 0.35 ? (worldPos - surfN * 0.02) : worldPos;
        vec4 vox;
        bool inGrid = sampleVoxelThermal(samplePos, vox);

        // Recover swaying leaf/grass faces pushed slightly past their block boundary by shader wind waves
        if (inGrid && vox.b < 0.01) {
            vec4 voxTry;
            if (normalConf > 0.35 && sampleVoxelThermal(worldPos, voxTry) && voxTry.b >= 0.01) {
                vox = voxTry;
                samplePos = worldPos;
            } else if (normalConf > 0.35 && sampleVoxelThermal(worldPos - surfN * 0.16, voxTry) && voxTry.b >= 0.01) {
                vox = voxTry;
                samplePos = worldPos - surfN * 0.16;
            } else if (sampleVoxelThermal(worldPos + rd * 0.16, voxTry) && voxTry.b >= 0.01) {
                vox = voxTry;
                samplePos = worldPos + rd * 0.16;
            }
        }

        // Authentic fire-volume occlusion: Minecraft fire is a hollow alpha-cutout sprite.
        // If the camera ray passed straight through an active flame/lava voxel immediately in front
        // of this hit surface (e.g. looking through gaps in the flame PNG at a tree trunk or grass),
        // treat the sightline as looking through roaring glowing flame gas rather than cold bark!
        float fireGasHeat = 0.0;
        float fireGasBloom = 0.0;
        if (inGrid) {
            vec4 vFront1;
            vec4 vFront2;
            bool hasF1 = sampleVoxelThermal(worldPos - rd * 0.24, vFront1) && vFront1.a > 0.90;
            bool hasF2 = sampleVoxelThermal(worldPos - rd * 0.56, vFront2) && vFront2.a > 0.90;
            if (hasF1 || hasF2) {
                vec4 vF = hasF1 ? vFront1 : vFront2;
                fireGasHeat = decodeVoxelTemp(vF.r);
                fireGasBloom = 0.92;
            }
        }

        float gridWeight = 0.0;
        if (inGrid && vox.b >= 0.01) {
            vec3 relGrid = (samplePos - GridOriginAndSize.xyz) / vec3(GRID_X, GRID_Y, GRID_Z);
            vec3 edgeDist = min(relGrid, 1.0 - relGrid) * vec3(GRID_X, GRID_Y, GRID_Z);
            float minEdge = min(edgeDist.x, min(edgeDist.y, edgeDist.z));
            gridWeight = smoothstep(0.0, 4.0, minEdge);
        }

        float ndl = mix(0.45, max(0.0, dot(surfN, sunDir)), normalConf);
        float farTempC = ambientC + solarHeatBoostC * (0.22 + 0.72 * ndl) * 0.85;
        // Smooth far-field fire/lava detection beyond the 32m voxel atlas
        float warmEmit = max(0.0, sceneRgb.r - max(sceneRgb.g * 0.62, sceneRgb.b * 1.55));
        float farFire = smoothstep(0.60, 0.94, sceneRgb.r) * smoothstep(0.22, 0.54, warmEmit);
        farTempC = mix(farTempC, 720.0, farFire);
        float farBloom = farFire * 0.95;

        if (gridWeight > 0.001) {
            float voxTempC = decodeVoxelTemp(vox.r);
            float skyLight = vox.g;
            float emissivity = vox.b;
            float activeGlow = vox.a;

            if (activeGlow < 0.35) {
                float solarScale = (0.30 + 0.70 * ndl) * mix(0.45, 1.15, emissivity);
                voxTempC += solarHeatBoostC * skyLight * solarScale;
            }
            // LWIR-opaque glass reflects ambient/sky temperature
            if (emissivity > 0.01 && emissivity < 0.14) {
                float fresnel = pow(1.0 - max(0.0, dot(surfN, -rd)), 2.0) * normalConf;
                voxTempC = mix(ambientC - 1.5, skyTempC + 14.0, 0.35 + 0.45 * fresnel);
            }
            float voxBloom = 0.0;
            if (activeGlow > 0.25) {
                voxBloom = clamp((activeGlow - 0.20) * 1.25, 0.0, 1.0);
            }
            tempC = mix(farTempC, voxTempC, gridWeight);
            bloomSrc = max(bloomSrc, mix(farBloom, voxBloom, gridWeight));
        } else {
            tempC = farTempC;
            bloomSrc = max(bloomSrc, farBloom);
        }

        if (fireGasBloom > 0.0) {
            tempC = max(tempC, fireGasHeat);
            bloomSrc = max(bloomSrc, fireGasBloom);
        }

        // Gentle normal shading for dimensional terrain without harsh texture grain
        float normalShade = (surfN.y * 1.2 + dot(surfN, vec3(0.4, 0.7, -0.5)) * 0.9) * normalConf;
        tempC += normalShade + (sceneLum - 0.4) * 0.65;
    }

    // Volumetric Aerial Heat Plumes: Fireballs, Mushroom Caps/Stems & Rocket Motor Exhaust Trails
    for (int i = 0; i < 48; i++) {
        if (i >= emitterCount) break;
        int base = i * 3;
        vec4 e0 = Emitters[base];
        vec4 e1 = Emitters[base + 1];
        vec4 e2 = Emitters[base + 2];

        int shape = int(floor(e1.w + 0.001));
        float glowW = fract(e1.w);
        float eTemp = e0.w;

        if (shape == 1) {
            float boundR = max(0.5, e2.w);
            float tRay = dot(e0.xyz, rd);
            if (tRay > -boundR && tRay < sceneDist + boundR) {
                float tClamped = max(0.0, tRay);
                vec3 delta = rd * tClamped - e0.xyz;
                float rx = e2.x > 0.1 ? e2.x : boundR;
                float ry = e2.y > 0.1 ? e2.y : boundR;
                float normDist = length(vec3(delta.x / rx, delta.y / ry, delta.z / rx));
                if (normDist < 2.2) {
                    float core = 1.0 - smoothstep(0.0, 1.0, normDist);
                    float outerHalo = exp(-pow(normDist / 1.18, 2.0));
                    tempC = max(tempC, mix(tempC, eTemp, core * 0.94 + outerHalo * 0.42));
                    bloomSrc = max(bloomSrc, outerHalo * glowW * 1.15);
                }
            }
        } else if (shape == 2) {
            float baseR = max(0.2, e2.x);
            float plumeLen = max(1.0, e2.y);
            bool isStemColumn = e2.z > 0.5;
            vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
            float perp = res.x;
            float along = res.y;
            float rayT = res.z;
            if (rayT > 0.1 && rayT < sceneDist + baseR * 1.5) {
                float localR = isStemColumn
                        ? mix(baseR * 1.15, baseR * 1.55, along)
                        : mix(baseR, baseR * 2.4, along);
                if (perp < localR * 2.4) {
                    float radial = exp(-pow(perp / max(0.15, localR), 2.0));
                    float axial = isStemColumn
                            ? (smoothstep(0.0, 0.10, along) * smoothstep(1.08, 0.80, along))
                            : pow(max(0.0, 1.0 - along), 1.35);
                    float plumeTemp = mix(ambientC, eTemp, radial * axial);
                    tempC = max(tempC, plumeTemp);
                    bloomSrc = max(bloomSrc, radial * axial * glowW * 0.95);
                }
            }
        }
    }

    // Atmospheric LWIR distance attenuation
    if (hasSceneHit) {
        float trans = exp(-sceneDist * haze * 0.0085);
        tempC = mix(ambientC + solarHeatBoostC * 0.25, tempC, trans);
        bloomSrc *= mix(0.45, 1.0, trans);
    }

    float sig = normalizeDisplayTemp(tempC, minDisplayC, maxDisplayC);
    return vec2(clamp(sig, 0.0, 1.0), clamp(bloomSrc, 0.0, 1.0));
}

void main() {
    // Compute geometric normal once at pixel center (keeps dFdx/dFdy in uniform control flow)
    float rawDepth0 = texture(DepthSampler, texCoord).r;
    bool hasHit0 = rawDepth0 > 0.00001;
    vec3 pNear0 = reconstructRelWorldPos(texCoord, 0.8);
    vec3 pFar0 = reconstructRelWorldPos(texCoord, 0.1);
    vec3 rd0 = normalize(pFar0 - pNear0);
    vec3 hitRel0 = hasHit0 ? reconstructRelWorldPos(texCoord, rawDepth0) : (rd0 * 900.0);
    float dist0 = hasHit0 ? length(hitRel0) : 900.0;

    vec3 surfN = vec3(0.0, 1.0, 0.0);
    float normalConf = 0.0;
    vec3 dpx = dFdx(hitRel0);
    vec3 dpy = dFdy(hitRel0);
    if (hasHit0) {
        float maxEdge = max(length(dpx), length(dpy));
        float edgeLimit = max(0.35, dist0 * 0.025);
        float rawConf = 1.0 - smoothstep(edgeLimit * 0.45, edgeLimit * 1.45, maxEdge);
        vec3 nCross = cross(dpx, dpy);
        float nLen = length(nCross);
        if (nLen > 1e-5 && rawConf > 0.001) {
            surfN = nCross / nLen;
            if (dot(surfN, rd0) > 0.0) {
                surfN = -surfN;
            }
            normalConf = rawConf;
        }
    }

    vec3 sunDir = normalize(SunAndSolar.xyz);
    int emitterCount = int(ModeAndSignal.w + 0.5);

    // 4-tap rotated-grid sub-pixel supersampling across this LWIR sensor pixel footprint:
    // eliminates moire on distant burning grass, foliage edges, and thin fire cutouts!
    vec2 px = 1.0 / max(ScreenTimeZ.xy, vec2(1.0));
    vec2 s0 = evaluateSample(clamp(texCoord + px * vec2( 0.28,  0.10), 0.0, 1.0), surfN, normalConf, sunDir, emitterCount);
    vec2 s1 = evaluateSample(clamp(texCoord + px * vec2(-0.10,  0.28), 0.0, 1.0), surfN, normalConf, sunDir, emitterCount);
    vec2 s2 = evaluateSample(clamp(texCoord + px * vec2(-0.28, -0.10), 0.0, 1.0), surfN, normalConf, sunDir, emitterCount);
    vec2 s3 = evaluateSample(clamp(texCoord + px * vec2( 0.10, -0.28), 0.0, 1.0), surfN, normalConf, sunDir, emitterCount);

    // Average signal cleanly; let strong blazing sub-pixels retain heat bloom energy
    float avgSig = (s0.x + s1.x + s2.x + s3.x) * 0.25;
    float avgBloom = (s0.y + s1.y + s2.y + s3.y) * 0.25;
    float maxBloom = max(max(s0.y, s1.y), max(s2.y, s3.y));
    float outBloom = mix(avgBloom, maxBloom, 0.45);

    fragColor = vec4(avgSig, outBloom, 0.0, 1.0);
}
