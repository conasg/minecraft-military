#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D EntityMaskSampler;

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

vec3 reconstructRelWorldPos(vec2 uv, float rawDepth) {
    vec2 ndcXY = uv * 2.0 - 1.0;
    float ndcZ = (ScreenTimeZ.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
    vec4 clip = vec4(ndcXY, ndcZ, 1.0);
    vec4 world = InvViewProj * clip;
    return world.xyz / max(abs(world.w), 1e-6);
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

// Extracts ONLY genuine superheated bloom energy (fire, lava, blazing entities, explosions, sun)
// at half resolution so the quarter-res Gaussian blur creates soft, roaring IR halation without
// ever blurring or crawling normal world outlines.
void main() {
    vec3 rgb = texture(InSampler, texCoord).rgb;
    float rawDepth = texture(DepthSampler, texCoord).r;
    bool hasSceneHit = rawDepth > 0.00001;
    float bloom = 0.0;

    if (!hasSceneHit) {
        vec3 sunDir = normalize(SunAndSolar.xyz);
        if (sunDir.y > -0.10) {
            vec3 pNear = reconstructRelWorldPos(texCoord, 0.8);
            vec3 pFar = reconstructRelWorldPos(texCoord, 0.1);
            vec3 rd = normalize(pFar - pNear);
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - EnvFlags.x * 0.65);
            bloom = max(bloom, (smoothstep(0.992, 0.999, sunDot) * 1.0 + pow(sunDot, 14.0) * 0.40) * dayGate);
        }
    } else {
        // Direct fire, lava, campfires, torches, glowing embers in the rendered image
        float warmPurity = clamp((rgb.r - rgb.b) / max(rgb.r, 0.06), 0.0, 1.0);
        float directFlame = smoothstep(0.62, 0.94, rgb.r) * smoothstep(0.50, 0.82, warmPurity);
        bloom = max(bloom, directFlame);

        // Blazing entities / hot machines from the 3D mask (green channel carries bloom intensity)
        vec4 entMask = texture(EntityMaskSampler, texCoord);
        if (entMask.a > 0.5 && entMask.g > 0.25) {
            bloom = max(bloom, (entMask.g - 0.20) * 1.25);
        }
    }

    // Active volumetric explosions, mushroom clouds & rocket exhaust plumes
    int emitterCount = int(ModeAndSignal.w + 0.5);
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

            if (shape == 1) {
                float boundR = max(0.5, e2.w);
                float tRay = dot(e0.xyz, rd);
                if (tRay > -boundR && tRay < sceneDist + boundR) {
                    vec3 delta = rd * max(0.0, tRay) - e0.xyz;
                    float rx = e2.x > 0.1 ? e2.x : boundR;
                    float ry = e2.y > 0.1 ? e2.y : boundR;
                    float normDist = length(vec3(delta.x / rx, delta.y / ry, delta.z / rx));
                    if (normDist < 2.0) {
                        bloom = max(bloom, exp(-pow(normDist / 1.15, 2.0)) * glowW);
                    }
                }
            } else if (shape == 2) {
                float baseR = max(0.2, e2.x);
                float plumeLen = max(1.0, e2.y);
                bool isStem = e2.z > 0.5;
                vec3 res = raySegmentClosest(rd, e0.xyz, normalize(e1.xyz), plumeLen);
                if (res.z > 0.1 && res.z < sceneDist + baseR * 1.5) {
                    float localR = isStem ? mix(baseR * 1.15, baseR * 1.55, res.y) : mix(baseR, baseR * 2.4, res.y);
                    if (res.x < localR * 2.2) {
                        float radial = exp(-pow(res.x / max(0.15, localR), 2.0));
                        float axial = isStem
                                ? (smoothstep(0.0, 0.10, res.y) * smoothstep(1.08, 0.80, res.y))
                                : pow(max(0.0, 1.0 - res.y), 1.35);
                        bloom = max(bloom, radial * axial * glowW * 0.90);
                    }
                }
            }
        }
    }

    fragColor = vec4(clamp(bloom, 0.0, 1.0), 0.0, 0.0, 1.0);
}
