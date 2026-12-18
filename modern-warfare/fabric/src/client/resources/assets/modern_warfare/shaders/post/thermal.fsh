#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D VoxelSampler;

// std140 layout matching ThermalPostEffect.java (2480 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = size, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 ModeAndSignal;        // x = mode (0=Ironbow goggles, 1=Mono White-Hot FPV), y = uavSignal, z = goggleVig, w = emitterCount
    vec4 CamPosAndPad;         // xyz = camPos
    vec4 GridOriginAndSize;    // xyz = voxelOrigin, w = 64.0
    vec4 SunAndSolar;          // xyz = sunDir, w = solarWashout [0..1]
    vec4 EnvTemps;             // x = ambientC, y = skyTempC, z = minDisplayC, w = maxDisplayC
    vec4 EnvSolarHaze;         // x = solarHeatBoostC, y = atmosphericHaze
    vec4 Emitters[144];        // 48 emitters x 3 vec4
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
const float FPV_LINES = 240.0;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 345.45));
    p += dot(p, p + 34.345);
    return fract(p.x * p.y);
}

float hash11(float x) {
    return fract(sin(x * 78.233) * 43758.5453);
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
    float a = 1.0; // dot(rd, rd)
    float b = dot(rd, segDir);
    float c = 1.0; // dot(segDir, segDir)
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
    bool isMonoFpv = ModeAndSignal.x > 0.5;
    float signal = clamp(ModeAndSignal.y, 0.0, 1.0);
    float degrade = 1.0 - signal;
    float timeSec = ScreenTimeZ.z;
    vec2 uv = texCoord;

    // 1. For analog FPV thermal downlink: transient blocky datamosh + 240-line analog quantization
    vec2 sampleUv = uv;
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

    // 2. Reconstruct camera ray & exact 3D scene point from reversed-Z DepthSampler (sky = 0.0, near = 1.0)
    float rawDepth = texture(DepthSampler, sampleUv).r;
    bool hasSceneHit = rawDepth > 0.00001;
    vec3 pNear = reconstructRelWorldPos(sampleUv, 0.8);
    vec3 pFar = reconstructRelWorldPos(sampleUv, 0.1);
    vec3 rd = normalize(pFar - pNear);
    vec3 hitRel = hasSceneHit ? reconstructRelWorldPos(sampleUv, rawDepth) : (rd * 900.0);
    float sceneDist = hasSceneHit ? length(hitRel) : 900.0;

    // Exact screen-space geometric normal with smooth confidence weighting so alpha-cutout tree leaves
    // and sub-pixel silhouette edges NEVER snap or flicker between valid/invalid normals when panning!
    vec3 surfN = vec3(0.0, 1.0, 0.0);
    float normalConf = 0.0;
    if (hasSceneHit) {
        vec3 dpx = dFdx(hitRel);
        vec3 dpy = dFdy(hitRel);
        float maxEdge = max(length(dpx), length(dpy));
        float edgeLimit = max(0.35, sceneDist * 0.022);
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

    vec3 sceneRgb = texture(InSampler, sampleUv).rgb;
    float sceneLum = dot(sceneRgb, LUMA);
    vec2 pxStep = 1.0 / max(ScreenTimeZ.xy, vec2(1.0));
    float lumR = dot(texture(InSampler, clamp(sampleUv + vec2(pxStep.x, 0.0), 0.0, 1.0)).rgb, LUMA);
    float lumU = dot(texture(InSampler, clamp(sampleUv + vec2(0.0, pxStep.y), 0.0, 1.0)).rgb, LUMA);
    float edgeDetail = (sceneLum - 0.5 * (lumR + lumU));

    vec3 sunDir = normalize(SunAndSolar.xyz);
    float solarWashout = SunAndSolar.w;
    float ambientC = EnvTemps.x;
    float skyTempC = EnvTemps.y;
    float minDisplayC = EnvTemps.z;
    float maxDisplayC = EnvTemps.w;
    float solarHeatBoostC = EnvSolarHaze.x;
    float haze = EnvSolarHaze.y;
    float handTempC = EnvSolarHaze.z;

    // 3. Evaluate baseline temperature (sky vs 3D thermal voxel world vs distant terrain)
    float tempC;
    float hotHalo = 0.0;
    bool hitInGrid = false;
    bool hitInAirSpace = false;
    bool hitInVegetation = false;
    bool isFirstPersonHand = false;

    if (!hasSceneHit) {
        // Clear sky: cool at zenith, warmer toward horizon
        float elev = clamp(rd.y, 0.0, 1.0);
        tempC = mix(skyTempC + 10.0, skyTempC, pow(elev, 0.55));
        // Direct daytime sun disc & optical glare bloom!
        if (sunDir.y > -0.08) {
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.08, 0.15, sunDir.y) * (1.0 - haze * 0.65);
            float sunDisc = smoothstep(0.9965, 0.9992, sunDot) * 950.0;
            float sunGlow = (pow(sunDot, 22.0) * 190.0 + pow(sunDot, 4.0) * 34.0) * dayGate;
            tempC += (sunDisc + sunGlow) * dayGate;
            hotHalo += (pow(sunDot, 12.0) * 0.85 + pow(sunDot, 3.0) * 0.30) * dayGate;
        }
    } else {
        vec3 worldPos = CamPosAndPad.xyz + hitRel;
        // Detect whether the hit surface sits inside an AIR voxel (entity heads, limbs, tails, wings)
        // vs inside a SOLID block or non-solid grass/flower voxel (B = 180/255 ~ 0.706):
        // Checking BOTH floor(worldPos) and worldPos + rd*0.03 prevents paper-thin grass blades from
        // poking into air voxels and catching nearby animal heat!
        vec4 voxExact;
        bool inGridExact = sampleVoxelThermal(worldPos, voxExact);
        vec4 voxNear;
        bool inGridNear = sampleVoxelThermal(worldPos + rd * 0.03, voxNear);
        hitInGrid = inGridNear && inGridExact;
        hitInAirSpace = hitInGrid && (voxExact.b < 0.01) && (voxNear.b < 0.01);
        hitInVegetation = (inGridExact && voxExact.b > 0.68 && voxExact.b < 0.73)
                || (inGridNear && voxNear.b > 0.68 && voxNear.b < 0.73);
        // Detect first-person arm/held-item rendered into the near compressed hand depth zone (Iris):
        // sits in open air space directly in front of the camera (< 0.62 blocks), distinct from walls!
        isFirstPersonHand = (ModeAndSignal.z > 0.5) && (sceneDist < 0.62)
                && (hitInAirSpace || !hitInGrid);

        if (isFirstPersonHand) {
            float normalShade = (surfN.y * 1.1 + dot(surfN, vec3(0.4, 0.7, -0.5)) * 0.9) * normalConf;
            tempC = handTempC + normalShade + (sceneLum - 0.45) * 2.4;
            if (handTempC > 180.0) {
                hotHalo += 0.35;
            }
        } else {
            // Always step slightly inward along the stable camera ray +rd (NEVER noisy dFdx/dFdy surfN!)
            // so leaf cutouts and block corners never flicker across voxel boundaries when looking around.
            vec3 samplePos = worldPos + rd * 0.06;
            vec4 vox;
            bool inGrid = sampleVoxelThermal(samplePos, vox);
            // If a thin/cutout surface (leaf corner, pane, torch) poked into an air voxel (B == 0), step back slightly
            if (inGrid && vox.b < 0.01) {
                vec4 voxBack;
                if (sampleVoxelThermal(worldPos - rd * 0.05, voxBack) && voxBack.b >= 0.01) {
                    vox = voxBack;
                }
            }

            // Edge blend out cleanly across the outer 4 blocks of the 64x32x64 grid
            float gridWeight = 0.0;
            if (inGrid && vox.b >= 0.01) {
                vec3 relGrid = (samplePos - GridOriginAndSize.xyz) / vec3(GRID_X, GRID_Y, GRID_Z);
                vec3 edgeDist = min(relGrid, 1.0 - relGrid) * vec3(GRID_X, GRID_Y, GRID_Z);
                float minEdge = min(edgeDist.x, min(edgeDist.y, edgeDist.z));
                gridWeight = smoothstep(0.0, 4.0, minEdge);
            }

            // Smooth normal-weighted sun incidence: crisp on flat walls/roofs, flicker-free on alpha-cutout leaves
            float ndl = mix(0.45, max(0.0, dot(surfN, sunDir)), normalConf);
            float farTempC = ambientC + solarHeatBoostC * (0.22 + 0.72 * ndl) * 0.85;
            // Detect blazing far-field fire/lava/explosion pixels from warm high-luminance orange-red emission
            float warmEmit = max(0.0, sceneRgb.r - max(sceneRgb.g * 0.55, sceneRgb.b * 1.45));
            if (sceneRgb.r > 0.72 && warmEmit > 0.25) {
                float farFire = clamp((warmEmit - 0.25) * 2.4, 0.0, 1.0);
                farTempC = max(farTempC, mix(140.0, 720.0, farFire));
                hotHalo += farFire * 0.35;
            }

            if (gridWeight > 0.001) {
                float voxTempC = decodeVoxelTemp(vox.r);
                float skyLight = vox.g;
                float emissivity = vox.b;
                float activeGlow = vox.a;

                // Daytime solar heating on sky-exposed passive surfaces (baked roofs/cliffs vs shaded caves)
                if (activeGlow < 0.35) {
                    float solarScale = (0.30 + 0.70 * ndl) * mix(0.45, 1.15, emissivity);
                    voxTempC += solarHeatBoostC * skyLight * solarScale;
                }
                // LWIR-opaque glass (B = 20/255 ~ 0.078) reflects ambient/sky temp instead of transmitting heat
                if (emissivity > 0.01 && emissivity < 0.14) {
                    float fresnel = pow(1.0 - max(0.0, dot(surfN, -rd)), 2.0) * normalConf;
                    voxTempC = mix(ambientC - 1.5, skyTempC + 14.0, 0.35 + 0.45 * fresnel);
                }
                if (activeGlow > 0.5) {
                    hotHalo += activeGlow * 0.45;
                }
                tempC = mix(farTempC, voxTempC, gridWeight);
            } else {
                tempC = farTempC;
            }

            // Digital Detail Enhancement (DDE): weighted by normalConf so foliage cutouts stay silky-smooth
            // while solid walls, roofs, cliffs, and buildings retain sharp FLIR micro-contrast
            float normalShade = (surfN.y * 1.2 + dot(surfN, vec3(0.4, 0.7, -0.5)) * 0.9) * normalConf;
            float dde = clamp(edgeDetail * 5.0, -1.6, 1.6) * normalConf;
            tempC += normalShade + dde + (sceneLum - 0.4) * 1.1;
        }
    }

    // 4. Dynamic World-Space Thermal Emitters: Players, Animals, Drones, Rocket Motors, Explosions!
    int emitterCount = int(ModeAndSignal.w + 0.5);
    for (int i = 0; i < 48; i++) {
        if (i >= emitterCount) break;
        int base = i * 3;
        vec4 e0 = Emitters[base];     // relCenter.xyz, tempC
        vec4 e1 = Emitters[base + 1]; // halfExtents or dir, shape + glowFrac
        vec4 e2 = Emitters[base + 2]; // aux (headBoost / nozzleR, plumeLen, ...)

        int shape = int(floor(e1.w + 0.001));
        float glowW = fract(e1.w);
        float eTemp = e0.w;

        if (shape == 0) {
            // Oriented 3D entity envelope matched against exact scene depth:
            // Never paint nearby world entities onto the wearer's own first-person arm/hand!
            if (!hasSceneHit || isFirstPersonHand) continue;
            vec3 d = hitRel - e0.xyz;
            float coreW = max(0.18, e1.x);
            float coreH = max(0.18, e1.y);
            float extFwd = max(coreW, e1.z);
            vec2 fwd = e2.xy;
            float fwdLen = length(fwd);
            fwd = fwdLen > 0.1 ? (fwd / fwdLen) : vec2(0.0, 1.0);
            vec2 right = vec2(-fwd.y, fwd.x);
            float extSide = max(coreW, e2.z);
            float extTop = max(0.12, e2.w);

            float localFwd = dot(d.xz, fwd);
            float localRight = dot(d.xz, right);
            float localY = d.y;

            // Keep lower-zone core snug around hooves/legs and exclude green grass blades inside grass voxels
            bool isFoliagePixel = hitInVegetation
                    && (sceneRgb.g > max(sceneRgb.r, sceneRgb.b) * 1.06);
            float coreScale = (hitInVegetation && localY < 0.05) ? 0.84 : 1.04;
            bool inCore = !isFoliagePixel
                    && abs(localFwd) <= coreW * coreScale
                    && abs(localRight) <= coreW * coreScale
                    && localY >= -coreH
                    && localY <= coreH * 1.06;

            bool allowExtended = (hitInAirSpace && !hitInVegetation) || !hitInGrid;
            float fwdLim = hitInAirSpace ? extFwd : max(coreW * 1.55, extFwd * 0.78);
            float sideLim = hitInAirSpace ? extSide : max(coreW * 1.30, extSide * 0.82);
            float topLim = coreH + (hitInAirSpace ? extTop : extTop * 0.65);
            float botLim = -coreH - (hitInAirSpace ? 0.04 : 0.0);

            bool inExtended = allowExtended
                    && abs(localFwd) <= fwdLim
                    && abs(localRight) <= sideLim
                    && localY >= botLim
                    && localY <= topLim;

            if (inCore || inExtended) {
                // Smooth organic core-to-limb thermal gradient: torso/head warmest, outer limb tips slightly cooler
                float nf = abs(localFwd) / max(0.2, fwdLim);
                float nr = abs(localRight) / max(0.2, sideLim);
                float ny = abs(localY) / max(0.2, topLim);
                float edgeFrac = clamp(max(max(nf, nr), ny), 0.0, 1.0);
                float headWarm = (localFwd > 0.0 && localY > 0.0) ? 1.4 : 0.0;
                float detail = (sceneLum - 0.45) * 1.4;
                float entityTemp = eTemp + headWarm + detail - edgeFrac * 2.4;
                tempC = max(tempC, entityTemp);
                if (eTemp > 160.0) {
                    hotHalo += glowW * 0.40 * (1.0 - edgeFrac * 0.5);
                }
            } else if (glowW > 0.35 && eTemp > 180.0) {
                // Subtle infrared optical bloom around burning entities & hot engines
                float tRay = dot(e0.xyz, rd);
                if (tRay > 0.2 && tRay < sceneDist + 1.5) {
                    float perp = length(rd * tRay - e0.xyz);
                    float haloR = max(1.0, max(extFwd, coreH) * 2.0);
                    if (perp < haloR) {
                        float f = 1.0 - perp / haloR;
                        hotHalo += f * f * glowW * 0.45;
                    }
                }
            }
        } else if (shape == 1) {
            // Spherical volumetric fireball / active explosion / flaming projectile (visible in air & sky!)
            float radius = max(0.5, e2.w);
            float tRay = dot(e0.xyz, rd);
            if (tRay > -radius && tRay < sceneDist + radius) {
                float tClamped = max(0.0, tRay);
                float perp = length(rd * tClamped - e0.xyz);
                if (perp < radius * 2.6) {
                    float core = 1.0 - smoothstep(0.0, radius, perp);
                    float outerHalo = exp(-pow(perp / max(0.6, radius * 1.25), 2.0));
                    // Blazing core saturates thermal display; outer halo blooms smoothly
                    tempC = max(tempC, mix(tempC, eTemp, core * 0.96 + outerHalo * 0.45));
                    hotHalo += outerHalo * glowW * 1.15;
                }
            }
        } else if (shape == 2) {
            // Rocket / jet / piston exhaust plume cone trailing behind missile along e1.xyz
            float nozzleR = max(0.2, e2.x);
            float plumeLen = max(1.0, e2.y);
            vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
            float perp = res.x;
            float along = res.y;
            float rayT = res.z;
            if (rayT > 0.1 && rayT < sceneDist + nozzleR * 1.5) {
                float localR = mix(nozzleR, nozzleR * 2.4, along);
                if (perp < localR * 2.5) {
                    float radial = exp(-pow(perp / max(0.15, localR), 2.0));
                    float axial = pow(max(0.0, 1.0 - along), 1.35);
                    float plumeTemp = mix(ambientC, eTemp, radial * axial);
                    tempC = max(tempC, plumeTemp);
                    hotHalo += radial * axial * glowW * 0.90;
                }
            }
        }
    }

    // 5. Atmospheric LWIR distance attenuation (rain & humidity reduce long-range thermal contrast)
    if (hasSceneHit) {
        float trans = exp(-sceneDist * haze * 0.0085);
        tempC = mix(ambientC + solarHeatBoostC * 0.25, tempC, trans);
    }

    // 6. Map Celsius -> AGC display signal [0..1] + daytime solar bloom/washout + optical halation
    float sig = normalizeDisplayTemp(tempC, minDisplayC, maxDisplayC);

    // Daytime solar bloom & washout: looking toward/under midday sun floods the microbolometer
    if (solarWashout > 0.01) {
        float lookSun = max(0.0, dot(rd, sunDir));
        float glare = pow(lookSun, 3.0) * solarWashout * 0.55;
        // Compress black floor upward and bloom highlights in direct daytime sun
        sig = mix(sig, clamp(0.28 + 0.72 * sig + glare, 0.0, 1.0), solarWashout * 0.62);
        hotHalo += glare * 0.65;
    }

    // Add optical infrared halation / sensor bloom around blazing emitters (lava, fire, explosions, rockets)
    sig = clamp(sig + min(0.55, hotHalo * 0.42), 0.0, 1.0);

    // 7. Sensor output: Monochrome Analog FPV (B&W) vs Full-Color Ironbow Goggles
    if (isMonoFpv) {
        // Pure monochrome White-Hot analog video downlink (zero color!)
        float grainLines = mix(170.0, 68.0, degrade);
        vec2 gcell = floor(uv * vec2(grainLines * (ScreenTimeZ.x / max(ScreenTimeZ.y, 1.0)), grainLines));
        float gframe = hash11(floor(timeSec * 24.0));
        float grain = hash21(vec2(hash21(gcell), gframe)) - 0.5;
        sig += grain * mix(0.045, 0.82, degrade);

        // Subtle analog horizontal scanline modulation
        float scanline = 1.0 - 0.045 * sin(uv.y * FPV_LINES * 6.2831853);
        float contrast = mix(1.06, 2.5, degrade);
        sig = clamp((sig - 0.5) * contrast + 0.5, 0.0, 1.0) * scanline;

        float vig = 1.0 - smoothstep(0.56, 0.96, length(uv - 0.5));
        sig *= mix(0.78, 1.0, vig);
        sig = clamp(sig, 0.0, 1.0);
        fragColor = vec4(vec3(sig), 1.0);
        return;
    }

    // Color FLIR Ironbow Goggles (high-resolution uncooled microbolometer — fine subtle NETD grain)
    float netd = (hash21(gl_FragCoord.xy + floor(timeSec * 24.0) * 17.3) - 0.5) * 0.012;
    sig = clamp(sig + netd, 0.0, 1.0);

    vec3 outCol = sampleIronbow(sig);

    // Subtle dual-tube tactical binocular goggle optical vignette in first-person
    if (ModeAndSignal.z > 0.5) {
        float aspect = ScreenTimeZ.x / max(ScreenTimeZ.y, 1.0);
        vec2 p = (uv - 0.5) * vec2(aspect, 1.0);
        // Overlapping twin binocular lenses centered at ±0.26*aspect
        float sep = min(0.28 * aspect, 0.42);
        float dLeft = length(p - vec2(-sep, 0.0));
        float dRight = length(p - vec2(sep, 0.0));
        float lensD = min(dLeft, dRight);
        float lensMask = 1.0 - smoothstep(0.56, 0.72, lensD);
        // Slight edge darkening rather than harsh black circles so gameplay visibility stays great
        outCol *= mix(0.22, 1.0, lensMask);
    }

    fragColor = vec4(outCol, 1.0);
}
