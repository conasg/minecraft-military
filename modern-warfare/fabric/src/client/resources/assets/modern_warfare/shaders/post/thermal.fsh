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
const float GRID_Y = 48.0;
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

// Samples the 64x48x64 1-block-exact thermal voxel atlas packed into a 64x3072 2D texture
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

void main() {
    float rawDepth = texture(DepthSampler, texCoord).r;
    float noHandDepth = texture(NoHandDepthSampler, texCoord).r;
    bool hasSceneHit = rawDepth > 0.00001;
    vec3 pNear = reconstructRelWorldPos(texCoord, 0.8);
    vec3 pFar = reconstructRelWorldPos(texCoord, 0.1);
    vec3 rd = normalize(pFar - pNear);
    vec3 hitRel = hasSceneHit ? reconstructRelWorldPos(texCoord, rawDepth) : (rd * 900.0);
    float sceneDist = hasSceneHit ? length(hitRel) : 900.0;

    // Smooth geometric normal (computed once in uniform control flow)
    vec3 surfN = vec3(0.0, 1.0, 0.0);
    float normalConf = 0.0;
    vec3 dpx = dFdx(hitRel);
    vec3 dpy = dFdy(hitRel);
    if (hasSceneHit) {
        float maxEdge = max(length(dpx), length(dpy));
        float edgeLimit = max(0.35, sceneDist * 0.025);
        float rawConf = 1.0 - smoothstep(edgeLimit * 0.45, edgeLimit * 1.45, maxEdge);
        vec3 nCross = cross(dpx, dpy);
        float nLen = length(nCross);
        if (nLen > 1e-5 && rawConf > 0.001) {
            surfN = nCross / nLen;
            if (dot(surfN, rd) > 0.0) {
                surfN = -surfN;
            }
            normalConf = rawConf;
        }
    }

    // Cheap 4-tap bilinear pre-filter of InSampler eliminates distant burning-grass moire at ~0 GPU cost
    vec2 px = 0.35 / max(ScreenTimeZ.xy, vec2(1.0));
    vec3 sceneRgb = 0.25 * (
            texture(InSampler, clamp(texCoord + vec2( px.x,  px.y), 0.0, 1.0)).rgb
          + texture(InSampler, clamp(texCoord + vec2(-px.x,  px.y), 0.0, 1.0)).rgb
          + texture(InSampler, clamp(texCoord + vec2(-px.x, -px.y), 0.0, 1.0)).rgb
          + texture(InSampler, clamp(texCoord + vec2( px.x, -px.y), 0.0, 1.0)).rgb);
    float sceneLum = dot(sceneRgb, LUMA);

    vec3 sunDir = normalize(SunAndSolar.xyz);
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

    vec4 entMask = texture(EntityMaskSampler, texCoord);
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
        // Direct daytime sun disc & horizon glow centered strictly on Minecraft's real sun
        if (sunDir.y > -0.10) {
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - haze * 0.65);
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
        if (entTempC > 140.0) {
            bloomSrc += max(0.35, entGlow * 0.95);
        } else if (entTempC > 32.0) {
            bloomSrc += 0.04;
        }
    } else {
        vec3 worldPos = CamPosAndPad.xyz + hitRel;
        // Step 4.5 cm perpendicularly into flat block faces (stops ground-level grazing float jitter
        // right on y=N.000 seams!); sample slightly along ray for grazing/cutout geometry.
        vec3 samplePos = normalConf > 0.35 ? (worldPos - surfN * 0.045) : (worldPos + rd * 0.025);
        vec4 vox;
        bool inGrid = sampleVoxelThermal(samplePos, vox);

        // Recover swaying leaf/grass faces pushed slightly past their block boundary by shader wind waves
        if (inGrid && vox.b < 0.01) {
            vec4 voxTry;
            if (sampleVoxelThermal(worldPos, voxTry) && voxTry.b >= 0.01) {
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

        // Authentic fire-volume occlusion: looking through transparent gaps in a fire sprite at a
        // tree trunk or grass sees roaring glowing flame gas instead of cold bark behind it.
        float fireGasHeat = 0.0;
        float fireGasBloom = 0.0;
        if (inGrid) {
            vec4 vF;
            if (sampleVoxelThermal(worldPos - rd * 0.22, vF) && vF.a > 0.90) {
                fireGasHeat = decodeVoxelTemp(vF.r);
                fireGasBloom = 0.92;
            } else if (sampleVoxelThermal(worldPos - rd * 0.52, vF) && vF.a > 0.90) {
                fireGasHeat = decodeVoxelTemp(vF.r);
                fireGasBloom = 0.88;
            } else if (sampleVoxelThermal(worldPos - rd * 0.84, vF) && vF.a > 0.90) {
                fireGasHeat = decodeVoxelTemp(vF.r);
                fireGasBloom = 0.80;
            }
        }

        float gridWeight = 0.0;
        if (inGrid && vox.b >= 0.01) {
            vec3 relGrid = (samplePos - GridOriginAndSize.xyz) / vec3(GRID_X, GRID_Y, GRID_Z);
            vec3 edgeDist = min(relGrid, 1.0 - relGrid) * vec3(GRID_X, GRID_Y, GRID_Z);
            float minEdge = min(edgeDist.x, min(edgeDist.y, edgeDist.z));
            gridWeight = smoothstep(0.0, 5.0, minEdge);
        }

        float ndl = mix(0.45, max(0.0, dot(surfN, sunDir)), normalConf);
        // Seamlessly match outdoor solid ground inside the voxel atlas (ambientC + 0.8 + solarHeatBoostC * solarScale)
        float farTempC = ambientC + 0.8 + solarHeatBoostC * (0.30 + 0.70 * ndl) * 1.05;

        // Smooth far-field fire/lava detection beyond the voxel atlas (catches both orange AND bright yellow flames!)
        float warmEmit = max(0.0, sceneRgb.r - sceneRgb.b * 1.18);
        float farFire = smoothstep(0.58, 0.92, sceneRgb.r)
                * smoothstep(0.14, 0.44, warmEmit)
                * smoothstep(0.18, 0.45, sceneRgb.g);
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
            // LWIR-opaque glass reflects ambient/sky temperature (and still shows baked local fire reflections!)
            if (emissivity > 0.01 && emissivity < 0.14 && activeGlow < 0.15) {
                float fresnel = pow(1.0 - max(0.0, dot(surfN, -rd)), 2.0) * normalConf;
                voxTempC = mix(ambientC - 1.5, skyTempC + 14.0, 0.35 + 0.45 * fresnel);
            }
            float voxBloom = 0.0;
            if (activeGlow > 0.12) {
                voxBloom = clamp((activeGlow - 0.10) * 1.15, 0.0, 1.0);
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

        float normalShade = (surfN.y * 1.2 + dot(surfN, vec3(0.4, 0.7, -0.5)) * 0.9) * normalConf;
        tempC += normalShade + (sceneLum - 0.4) * 0.65;
    }

    // Volumetric Aerial Heat Plumes: Fireballs, Mushroom Caps/Stems & Rocket Motor Exhaust Trails
    int emitterCount = int(ModeAndSignal.w + 0.5);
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
    fragColor = vec4(clamp(sig, 0.0, 1.0), clamp(bloomSrc, 0.0, 1.0), 0.0, 1.0);
}
