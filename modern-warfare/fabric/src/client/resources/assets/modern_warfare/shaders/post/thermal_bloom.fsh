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
    vec4 EnvTemps;             // x = ambientC, y = blastFlash [0..1], z = minDisplayC, w = maxDisplayC
    vec4 EnvFlags;             // x = haze, y = handTempC, z = irisHandMode (+4 if BlastPostEffect wrote thermal alpha), w = radiationIntensity
    vec4 Emitters[144];        // 48 volumetric aerial emitters (missile exhaust plumes & fireballs) x 3 vec4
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

// Extracts superheated bloom energy (fire, lava, charred logs, hot entities, volumetric blasts, sun)
// at half resolution so our 2-stage tight + wide Gaussian blur radiates authentic IR optical halation.
void main() {
    vec4 inCol = texture(InSampler, texCoord);
    vec3 rgb = inCol.rgb;
    float rawDepth = texture(DepthSampler, texCoord).r;
    bool hasSceneHit = rawDepth > 0.00001;
    bool hasBlastThermal = EnvFlags.z >= 3.5;
    float bloom = 0.0;

    if (!hasSceneHit) {
        vec3 sunDir = normalize(SunAndSolar.xyz);
        if (sunDir.y > -0.10) {
            vec3 pNear = reconstructRelWorldPos(texCoord, 0.8);
            vec3 pFar = reconstructRelWorldPos(texCoord, 0.1);
            vec3 rd = normalize(pFar - pNear);
            float sunDot = max(0.0, dot(rd, sunDir));
            float dayGate = smoothstep(-0.10, 0.14, sunDir.y) * (1.0 - EnvFlags.x * 0.65);
            bloom = max(bloom, (smoothstep(0.992, 0.999, sunDot) * 1.0 + pow(sunDot, 14.0) * 0.45) * dayGate);
        }
    } else {
        // Direct fire, lava, campfires, torches, glowing embers in the rendered image
        float warmPurity = clamp((rgb.r - rgb.b) / max(rgb.r, 0.06), 0.0, 1.0);
        float directFlame = smoothstep(0.58, 0.92, rgb.r) * smoothstep(0.46, 0.80, warmPurity);
        bloom = max(bloom, directFlame);

        // Hot entities & hot blocks (charred logs, lava, fire, magma, torches, furnaces, generators)
        vec4 entMask = texture(EntityMaskSampler, texCoord);
        if (entMask.a > 0.5 && entMask.g > 0.18) {
            bloom = max(bloom, clamp((entMask.g - 0.15) * 1.20, 0.0, 1.0));
        }
    }

    // Exact 3D raymarched explosion fireball & mushroom cloud thermal heat from Overpressure
    if (hasBlastThermal && inCol.a > 0.25) {
        bloom = max(bloom, clamp((inCol.a - 0.22) * 1.35, 0.0, 1.0));
    }

    // Active flying missile exhaust plumes & flaming projectiles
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
                    float normDist = length(delta) / boundR;
                    if (normDist < 2.0) {
                        bloom = max(bloom, exp(-pow(normDist / 1.15, 2.0)) * glowW);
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
                        bloom = max(bloom, radial * axial * glowW * 0.90);
                    }
                }
            }
        }
    }

    fragColor = vec4(clamp(bloom, 0.0, 1.0), 0.0, 0.0, 1.0);
}
