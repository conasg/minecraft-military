#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D SensorSampler;
uniform sampler2D TightSampler;
uniform sampler2D WideSampler;

// std140 layout matching ThermalPostEffect.java (112 bytes)
layout(std140) uniform ThermalComposeParams {
    mat4 InvViewProj;
    vec4 ScreenTimeMode;   // xy = fullSize, z = timeSec, w = mode (0=Ironbow goggles, 1=Mono White-Hot FPV)
    vec4 SignalVigWash;    // x = uavSignal, y = goggleVig, z = solarWashout, w = radiationIntensity [0..1]
    vec4 SunDirAndPad;     // xyz = sunDir, w = unused
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const float FPV_LINES = 240.0;

// Non-periodic Interleaved Gradient Noise (zero horizontal/vertical Moire or moving foreground bands!)
float ignNoise(vec2 pixelPos, float frameIdx) {
    vec2 p = pixelPos + vec2(5.588238, 5.588238) * mod(frameIdx, 64.0);
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float hash21(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

float hash31(vec3 p) {
    p = fract(p * vec3(443.897, 441.423, 437.195));
    p += dot(p, p.yzx + 19.19);
    return fract((p.x + p.y) * p.z);
}

float hash11(float x) {
    return fract(sin(x * 78.233) * 43758.5453);
}

vec3 viewRayDir(vec2 uv) {
    vec2 ndcXY = uv * 2.0 - 1.0;
    vec4 pNear = InvViewProj * vec4(ndcXY, 0.8, 1.0);
    vec4 pFar = InvViewProj * vec4(ndcXY, 0.1, 1.0);
    return normalize((pFar.xyz / max(abs(pFar.w), 1e-6)) - (pNear.xyz / max(abs(pNear.w), 1e-6)));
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

// Authentic ionizing radiation interference on thermal microbolometer electronics:
//   - sparse crisp white-hot gamma/beta photodiode hits & short grazing streaks
//   - subtle horizontal ROIC readout-row static flicker proportional to dose
float evaluateRadiationStatic(vec2 uv, float timeSec, float radIntensity) {
    if (radIntensity <= 0.008) {
        return 0.0;
    }
    vec2 res = max(ScreenTimeMode.xy, vec2(1.0));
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

    // Subtle horizontal ROIC readout-line interference bursts when ionizing radiation hits sensor electronics
    float rowClock = floor(timeSec * 24.0);
    float rowIdx = floor(uv.y * 360.0);
    float rowRoll = hash21(vec2(rowIdx * 0.37, rowClock * 0.71));
    float rowBurst = step(1.0 - radIntensity * 0.075, rowRoll);
    float rowNoise = (hash21(vec2(floor(uv.x * 320.0), rowIdx + rowClock * 13.7)) - 0.5) * 0.24 * radIntensity;

    // Fine electronic static floor
    float elecStatic = (ignNoise(gl_FragCoord.xy, rowClock) - 0.5) * 0.065 * radIntensity;
    return hitMax + rowBurst * rowNoise + elecStatic;
}

void main() {
    bool isMonoFpv = ScreenTimeMode.w > 0.5;
    float timeSec = ScreenTimeMode.z;
    float signal = clamp(SignalVigWash.x, 0.0, 1.0);
    float degrade = 1.0 - signal;
    float goggleVig = SignalVigWash.y;
    float solarWashout = SignalVigWash.z;
    float radIntensity = SignalVigWash.w;
    vec3 sunDir = normalize(SunDirAndPad.xyz);

    vec2 uv = texCoord;
    vec2 sampleUv = uv;

    // For analog FPV thermal downlink: transient blocky datamosh + 240-line analog quantization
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
        vec2 feedSize = vec2(lines * (ScreenTimeMode.x / max(ScreenTimeMode.y, 1.0)), lines);
        sampleUv = (floor(uv * feedSize) + 0.5) / feedSize;
    }

    // Authentic uncooled microbolometer optics:
    //   - bilinear sensor sampling + PSF softness (smooths flame edges & foliage naturally)
    //   - 2-scale radiant optical bloom (inner flame body + wide IR lens halation)
    vec2 sRaw = texture(SensorSampler, sampleUv).rg;
    vec2 sTight = texture(TightSampler, sampleUv).rg;
    vec2 sWide = texture(WideSampler, sampleUv).rg;

    float baseSig = mix(sRaw.r, sTight.r, isMonoFpv ? 0.85 : 0.72);
    float innerBloom = max(sRaw.g * 0.45, sTight.g);
    float wideBloom = sWide.g;
    float sig = baseSig + innerBloom * (isMonoFpv ? 0.72 : 0.68) + wideBloom * (isMonoFpv ? 0.42 : 0.38);

    // Daytime solar washout & lens glare centered strictly on the sun
    if (solarWashout > 0.01) {
        vec3 rd = viewRayDir(sampleUv);
        float lookSun = max(0.0, dot(rd, sunDir));
        float glare = pow(lookSun, 3.0) * solarWashout * 0.55;
        sig = mix(sig, clamp(0.28 + 0.72 * sig + glare, 0.0, 1.0), solarWashout * 0.62);
    }

    // Ionizing radiation electronic interference (gamma hot-pixel hits + subtle ROIC static)
    float radNoise = evaluateRadiationStatic(uv, timeSec, radIntensity);
    sig = clamp(sig + radNoise, 0.0, 1.0);

    // Monochrome Analog FPV output (B&W White-Hot)
    if (isMonoFpv) {
        float grainLines = mix(170.0, 68.0, degrade);
        vec2 gcell = floor(uv * vec2(grainLines * (ScreenTimeMode.x / max(ScreenTimeMode.y, 1.0)), grainLines));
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

    // Color FLIR Ironbow Goggles (clean non-periodic microbolometer grain + smooth optical corner vignette)
    float netd = (ignNoise(gl_FragCoord.xy, floor(timeSec * 24.0)) - 0.5) * 0.007;
    sig = clamp(sig + netd, 0.0, 1.0);

    vec3 outCol = sampleIronbow(sig);
    // Crisp white photodiode speckle highlight on direct ionizing radiation hits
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
