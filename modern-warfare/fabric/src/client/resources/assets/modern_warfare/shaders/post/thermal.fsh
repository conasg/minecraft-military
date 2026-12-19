#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D VoxelSampler;
uniform sampler2D HeatFieldSampler;
uniform sampler2D SurfaceSampler;
uniform sampler2D EntityMaskSampler;

// std140 layout matching ThermalPostEffect.java (2480 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = sensorSize, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 ModeAndSignal;        // x = mode, y = uavSignal, z = goggleVig, w = emitterCount
    vec4 CamPosAndPad;         // xyz = camPos, w = surfOriginX
    vec4 GridOriginAndSize;    // xyz = voxelOrigin, w = surfOriginZ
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
const float HEAT_X = 32.0;
const float HEAT_Y = 24.0;
const float HEAT_Z = 32.0;
const float SURF_SIZE = 192.0;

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

// True 3D trilinear sampling of the smooth 32x24x32 diffused radiative heat field (zero block squares!)
vec2 sampleSmoothHeatField(vec3 worldPos) {
    vec3 h = (worldPos - GridOriginAndSize.xyz) * 0.5 - 0.5;
    if (h.x < 0.0 || h.x > (HEAT_X - 1.0)
            || h.y < 0.0 || h.y > (HEAT_Y - 1.0)
            || h.z < 0.0 || h.z > (HEAT_Z - 1.0)) {
        return vec2(0.0);
    }
    float y0 = floor(h.y);
    float y1 = min(HEAT_Y - 1.0, y0 + 1.0);
    float fy = h.y - y0;
    float u = (h.x + 0.5) / HEAT_X;
    float zC = clamp(h.z + 0.5, 0.5, HEAT_Z - 0.5);
    float v0 = (y0 * HEAT_Z + zC) / (HEAT_Y * HEAT_Z);
    float v1 = (y1 * HEAT_Z + zC) / (HEAT_Y * HEAT_Z);
    vec2 s0 = texture(HeatFieldSampler, vec2(u, v0)).rg;
    vec2 s1 = texture(HeatFieldSampler, vec2(u, v1)).rg;
    return mix(s0, s1, fy);
}

// Wide 192x192 (+/-96 block) top-down surface thermal map (water, snow, charred logs, fires, leaves, ground)
bool sampleSurfaceThermal(vec3 worldPos, out vec4 outSurf, out float surfWeight) {
    vec2 local = floor(worldPos.xz) - vec2(CamPosAndPad.w, GridOriginAndSize.w);
    if (local.x < 0.0 || local.x >= SURF_SIZE || local.y < 0.0 || local.y >= SURF_SIZE) {
        outSurf = vec4(0.0);
        surfWeight = 0.0;
        return false;
    }
    vec2 uv = (local + 0.5) / SURF_SIZE;
    outSurf = texture(SurfaceSampler, uv);
    vec2 edge = min(local, vec2(SURF_SIZE - 1.0) - local);
    surfWeight = smoothstep(0.0, 12.0, min(edge.x, edge.y));
    return true;
}

// Evaluates block thermal state (temperature + bloom) consistently for both 3D voxel & 2D surface maps
void evaluateBlockThermal(
        vec4 vox, float ndl, vec3 surfN, vec3 rd, float normalConf,
        float ambientC, float skyTempC, float solarHeatBoostC,
        out float outTempC, out float outBloom) {
    float voxTempC = decodeVoxelTemp(vox.r);
    float skyLight = vox.g;
    float emissivity = vox.b;
    float activeGlow = vox.a;

    if (activeGlow < 0.35) {
        float solarScale = (0.30 + 0.70 * ndl) * mix(0.45, 1.15, emissivity);
        voxTempC += solarHeatBoostC * skyLight * solarScale;
    }
    if (emissivity > 0.01 && emissivity < 0.14 && activeGlow < 0.15) {
        float fresnel = pow(1.0 - max(0.0, dot(surfN, -rd)), 2.0) * normalConf;
        voxTempC = mix(ambientC - 1.5, skyTempC + 14.0, 0.35 + 0.45 * fresnel);
    }
    outTempC = voxTempC;
    outBloom = activeGlow > 0.25 ? clamp((activeGlow - 0.20) * 1.25, 0.0, 1.0) : 0.0;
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

    // Cheap 4-tap bilinear pre-filter of InSampler eliminates distant burning-grass moire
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

        // 1. Ultra-far horizon baseline (>96 blocks): strictly immune to daylight sun glint!
        float farTempC = ambientC + 0.8 + solarHeatBoostC * (0.30 + 0.70 * ndl) * 0.95;
        // Only blazing deep-orange/red flames (low blue!) qualify beyond 96m — sunlit terrain/water NEVER triggers!
        float farFire = smoothstep(0.86, 0.98, sceneRgb.r)
                * smoothstep(0.24, 0.08, sceneRgb.b)
                * smoothstep(0.58, 0.82, sceneRgb.r - sceneRgb.b);
        farTempC = mix(farTempC, 720.0, farFire);
        float farBloom = farFire * 0.95;

        // 2. Wide 192x192 (+/-96 block) surface thermal map: seamlessly classifies water, snow,
        //    leaves, grass, charred logs, fire, and lava far beyond the 3D atlas (zero square seam!)
        vec4 surfVox = vec4(0.0);
        float surfW = 0.0;
        float midTempC = farTempC;
        float midBloom = farBloom;
        if (sampleSurfaceThermal(worldPos, surfVox, surfW) && surfVox.b >= 0.01) {
            float sTemp;
            float sBloom;
            evaluateBlockThermal(surfVox, ndl, surfN, rd, normalConf, ambientC, skyTempC, solarHeatBoostC, sTemp, sBloom);
            midTempC = mix(farTempC, sTemp, surfW);
            midBloom = mix(farBloom, sBloom, surfW);
        }

        // 3. Local 64x48x64 3D voxel atlas (caves, overhangs, interiors, exact per-block detail)
        float surfEmissivity = surfVox.b >= 0.01 ? surfVox.b : 0.92;
        if (gridWeight > 0.001) {
            float vTemp;
            float vBloom;
            evaluateBlockThermal(vox, ndl, surfN, rd, normalConf, ambientC, skyTempC, solarHeatBoostC, vTemp, vBloom);
            tempC = mix(midTempC, vTemp, gridWeight);
            bloomSrc = max(bloomSrc, mix(midBloom, vBloom, gridWeight));
            surfEmissivity = mix(surfEmissivity, vox.b, gridWeight);
        } else {
            tempC = midTempC;
            bloomSrc = max(bloomSrc, midBloom);
        }

        // 4. Smooth 3D trilinear diffused radiative heat reflection around fires/lava/campfires/torches
        //    (completely continuous across block boundaries — zero blocky square artifacts!)
        vec2 radField = sampleSmoothHeatField(worldPos);
        if (radField.x > 0.004) {
            // Reflective surfaces (water/glass/metal) mirror slightly more IR radiance
            float reflectBoost = (surfEmissivity > 0.01 && surfEmissivity < 0.55) ? 1.35 : 1.0;
            float heatAdd = radField.x * 115.0 * reflectBoost;
            tempC += heatAdd;
            bloomSrc = max(bloomSrc, radField.y * 0.55 * reflectBoost);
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
