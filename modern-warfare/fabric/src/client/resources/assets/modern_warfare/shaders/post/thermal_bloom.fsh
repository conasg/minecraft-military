#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D NoHandDepthSampler;
uniform sampler2D EntityMaskSampler;

// std140 layout matching ThermalPostEffect.java (2464 bytes)
layout(std140) uniform ThermalParams {
    mat4 InvViewProj;
    vec4 ScreenTimeZ;          // xy = fullSize, z = timeSec, w = isZZeroToOne (1=[0,1], 0=[-1,1])
    vec4 SensorAndLink;        // x = SENSOR_*, y = link signal, z = 1 when worn or held to the eye in first person, w = emitterCount
    vec4 SunAndSolar;          // xyz = sunDir, w = solarWashout [0..1]
    vec4 EnvTemps;             // x = ambientC, y = blastFlash [0..1], z = minDisplayC, w = maxDisplayC
    vec4 EnvFlags;             // x = haze, y = handTempC, z = irisHandMode (+4 if BlastPostEffect wrote thermal alpha), w = radiationIntensity
    vec4 DisplayParams;        // x = DISPLAY_*, y = thermal gain [0.1..1.0], zw = lwirRes
    vec4 Emitters[144];        // 48 volumetric aerial emitters (missile exhaust plumes & fireballs) x 3 vec4
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float VOXEL_MIN_C = -20.0;
const float VOXEL_KNEE_C = 100.0;
const float VOXEL_MAX_C = 1200.0;
const float VOXEL_KNEE_NORM = 0.65;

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

// Calibrated physical Celsius -> [0..1] thermal field so smoldering charred wood (88C -> 0.60)
// and living bodies (37C -> 0.50) are clearly separated from torches (0.76), roaring fire (0.94),
// and lava/explosions (1.00).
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

// Half-res extraction pass writing 3 channels for simultaneous 2-stage Gaussian blur:
//   R = calibrated thermal heat field [0..1] (pre-smoothed for ENVG-B smooth orange edge detection)
//   G = I2 optical image-intensifier bloom source (bright lights, fire, blasts & blinding daytime sun)
//   B = fiery thermal halation source (only superheated >200C flames/lava/blasts/sun, never charred wood/animals)
void main() {
    vec4 inCol = texture(InSampler, texCoord);
    vec3 rgb = inCol.rgb;
    float lum = dot(rgb, LUMA);
    float rawDepth = texture(DepthSampler, texCoord).r;
    float noHandDepth = texture(NoHandDepthSampler, texCoord).r;
    bool hasSceneHit = rawDepth > 0.00001;
    bool hasBlastThermal = EnvFlags.z >= 3.5;
    float handMode = hasBlastThermal ? (EnvFlags.z - 4.0) : EnvFlags.z;
    float solarWashout = SunAndSolar.w;
    float firstPerson = SensorAndLink.z;

    float heatVal = 0.0;
    float i2Bloom = 0.0;
    float hotBloom = 0.0;

    // 1. I2 optical bloom from bright scene illumination & blinding daytime sunlight overexposure
    float nightLightBloom = smoothstep(0.62, 0.98, lum) * 0.72;
    float dayOverexpose = smoothstep(0.20, 0.68, lum) * solarWashout * 1.15;
    i2Bloom = clamp(max(nightLightBloom, dayOverexpose), 0.0, 1.0);

    vec3 sunDir = normalize(SunAndSolar.xyz);
    float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - EnvFlags.x * 0.60);

    if (!hasSceneHit) {
        if (sunDir.y > -0.10) {
            vec3 pNear = reconstructRelWorldPos(texCoord, 0.8);
            vec3 pFar = reconstructRelWorldPos(texCoord, 0.1);
            vec3 rd = normalize(pFar - pNear);
            float sunDot = max(0.0, dot(rd, sunDir));
            float sunDisc = smoothstep(0.992, 0.999, sunDot);
            float sunGlow = pow(sunDot, 12.0) * 0.55;
            float sunHot = (sunDisc + sunGlow) * dayGate;
            heatVal = max(heatVal, sunHot);
            hotBloom = max(hotBloom, sunHot);
            i2Bloom = max(i2Bloom, clamp((sunDisc + pow(sunDot, 4.0) * 0.65) * dayGate + solarWashout * 0.85, 0.0, 1.0));
        }
    } else {
        // First-person hand / held warm item
        float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
        float handNdcMin = (ScreenTimeZ.w > 0.5) ? 0.436 : 0.310;
        bool inIrisHandBand = (ndcZ >= handNdcMin) && (ndcZ <= 0.564);
        bool isFirstPersonHand = (firstPerson > 0.5) && inIrisHandBand
                && ((handMode > 1.5 && (rawDepth - noHandDepth) > 0.0005)
                    || (handMode > 0.5 && handMode < 1.5));

        if (isFirstPersonHand) {
            float handHeat = mapTempToHeat(EnvFlags.y);
            heatVal = max(heatVal, handHeat * 0.85);
            if (handHeat > 0.72) {
                hotBloom = max(hotBloom, (handHeat - 0.65) * 2.2);
                i2Bloom = max(i2Bloom, (handHeat - 0.60) * 1.8);
            }
        } else {
            // Direct roaring fire, lava, and glowing flames in the rendered frame
            float warmPurity = clamp((rgb.r - rgb.b) / max(rgb.r, 0.06), 0.0, 1.0);
            float directFlame = smoothstep(0.60, 0.94, rgb.r) * smoothstep(0.48, 0.82, warmPurity);
            if (directFlame > 0.01) {
                heatVal = max(heatVal, directFlame * 0.94);
                hotBloom = max(hotBloom, directFlame * 0.95);
                i2Bloom = max(i2Bloom, directFlame * 0.92);
            }

            // Pixel-exact 3D entities, players, animals, drones, missiles, machines & hot blocks
            vec4 entMask = texture(EntityMaskSampler, texCoord);
            if (entMask.a > 0.5) {
                float entTempC = decodeVoxelTemp(entMask.r);
                float entHeat = mapTempToHeat(entTempC);
                heatVal = max(heatVal, entHeat);
                // Only genuinely blazing sources (>190C: fire, lava, torches, campfires, furnaces, missiles)
                // emit optical bloom — living bodies & smoldering charred wood stay crisp & non-blinding!
                if (entMask.g > 0.42) {
                    float flare = clamp((entMask.g - 0.42) / 0.56, 0.0, 1.0);
                    hotBloom = max(hotBloom, flare);
                    i2Bloom = max(i2Bloom, flare * 0.88);
                }
            }
        }
    }

    // Exact 3D raymarched explosion fireball & turbulent mushroom cloud heat from Overpressure
    if (hasBlastThermal && inCol.a > 0.01) {
        heatVal = max(heatVal, inCol.a);
        if (inCol.a > 0.25) {
            float blastFlare = clamp((inCol.a - 0.22) * 1.38, 0.0, 1.0);
            hotBloom = max(hotBloom, blastFlare);
            i2Bloom = max(i2Bloom, blastFlare);
        }
    }

    // Active flying missile exhaust plumes & flaming projectiles
    int emitterCount = int(SensorAndLink.w + 0.5);
    if (emitterCount > 0) {
        vec3 pNear = reconstructRelWorldPos(texCoord, 0.8);
        vec3 pFar = reconstructRelWorldPos(texCoord, 0.1);
        vec3 rd = normalize(pFar - pNear);
        float sceneDist = hasSceneHit ? length(reconstructRelWorldPos(texCoord, rawDepth)) : 900.0;

        for (int i = 0; i < 48; i++) {
            if (i >= emitterCount) break;
            int base = i * 3;
            vec4 e0 = Emitters[base];
            vec4 e1 = Emitters[base + 1];
            vec4 e2 = Emitters[base + 2];

            int shape = int(floor(e1.w + 0.001));
            float glowW = fract(e1.w);
            float eHeat = mapTempToHeat(e0.w);

            if (shape == 1) {
                float boundR = max(0.5, e2.w);
                float tRay = dot(e0.xyz, rd);
                if (tRay > -boundR && tRay < sceneDist + boundR) {
                    vec3 delta = rd * max(0.0, tRay) - e0.xyz;
                    float normDist = length(delta) / boundR;
                    if (normDist < 2.0) {
                        float falloff = exp(-pow(normDist / 1.15, 2.0));
                        heatVal = max(heatVal, falloff * eHeat);
                        hotBloom = max(hotBloom, falloff * glowW);
                        i2Bloom = max(i2Bloom, falloff * glowW * 0.90);
                    }
                }
            } else if (shape == 2) {
                float baseR = max(0.2, e2.x);
                float plumeLen = max(1.0, e2.y);
                vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
                if (res.z > 0.1 && res.z < sceneDist + baseR * 1.5) {
                    float localR = mix(baseR, baseR * 2.4, res.y);
                    if (res.x < localR * 2.2) {
                        float radial = exp(-pow(res.x / max(0.15, localR), 2.0));
                        float axial = pow(max(0.0, 1.0 - res.y), 1.35);
                        float w = radial * axial;
                        heatVal = max(heatVal, w * eHeat);
                        hotBloom = max(hotBloom, w * glowW * 0.92);
                        i2Bloom = max(i2Bloom, w * glowW * 0.85);
                    }
                }
            }
        }
    }

    fragColor = vec4(clamp(heatVal, 0.0, 1.0), clamp(i2Bloom, 0.0, 1.0), clamp(hotBloom, 0.0, 1.0), 1.0);
}
