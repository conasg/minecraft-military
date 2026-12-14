#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D TerrainSampler;
uniform sampler2D GasVolumeSampler;

// std140 layout matching BlastPostEffect.java (576 bytes total)
layout(std140) uniform BlastParams {
    mat4 InvViewProj;          // Camera-relative inverse (levelProj * viewRot)
    vec4 ScreenAndTime;        // xy = size, z = timeSec, w = isZZeroToOne (1 = [0,1], 0 = [-1,1])
    vec4 FlashAndBlur;         // x = skyFlash, y = retinalWhiteout, z = concussionBlur, w = empFlashTint
    vec4 ShockwaveAndCounts;   // x = rippleStrength, y = rippleProgress, z = activeBlastCount, w = dayLight
    vec4 SunAndAmbient;        // xyz = sunDir, w = radSpeckleIntensity [0..1]
    vec4 TerrainSpans;         // half-span in blocks for blasts 0..3
    vec4 TerrainDrops;         // min downhill drop in blocks (<= 0) for blasts 0..3
    vec4 Blasts[20];           // 4 blasts x 5 vec4 each
    vec4 GasVolumes[6];        // 2 indoor door-seeping 3D voxel gas/smoke volumes x 3 vec4 each
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float TERRAIN_HEIGHT_RANGE = 48.0;

// --- Fast 3D procedural value noise & FBM ---

float hash31(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float noise3D(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    vec3 u = f * f * (3.0 - 2.0 * f);

    float n000 = hash31(i + vec3(0.0, 0.0, 0.0));
    float n100 = hash31(i + vec3(1.0, 0.0, 0.0));
    float n010 = hash31(i + vec3(0.0, 1.0, 0.0));
    float n110 = hash31(i + vec3(1.0, 1.0, 0.0));
    float n001 = hash31(i + vec3(0.0, 0.0, 1.0));
    float n101 = hash31(i + vec3(1.0, 0.0, 1.0));
    float n011 = hash31(i + vec3(0.0, 1.0, 1.0));
    float n111 = hash31(i + vec3(1.0, 1.0, 1.0));

    float nx00 = mix(n000, n100, u.x);
    float nx10 = mix(n010, n110, u.x);
    float nx01 = mix(n001, n101, u.x);
    float nx11 = mix(n011, n111, u.x);
    float nxy0 = mix(nx00, nx10, u.y);
    float nxy1 = mix(nx01, nx11, u.y);
    return mix(nxy0, nxy1, u.z);
}

float fbm3(vec3 p) {
    float v = 0.0;
    float a = 0.54;
    v += a * noise3D(p);
    p = p * 2.07 + vec3(17.3, -11.7, 9.1);
    a *= 0.50;
    v += a * noise3D(p);
    p = p * 2.03 + vec3(-7.9, 13.4, -15.2);
    a *= 0.48;
    v += a * noise3D(p);
    return v;
}

float fbm2(vec3 p) {
    return 0.65 * noise3D(p) + 0.35 * noise3D(p * 2.09 + vec3(11.1, -6.7, 8.3));
}

float ign(vec2 px) {
    return fract(52.9829189 * fract(dot(px, vec2(0.06711056, 0.00583715))));
}

float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / max(k, 0.001), 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}

vec2 intersectSphere(vec3 rd, vec3 center, float radius) {
    vec3 oc = -center;
    float b = dot(oc, rd);
    float c = dot(oc, oc) - radius * radius;
    float disc = b * b - c;
    if (disc < 0.0) {
        return vec2(1e6, -1e6);
    }
    float s = sqrt(disc);
    return vec2(-b - s, -b + s);
}

vec3 reconstructRelWorldPos(vec2 uv, float rawDepth) {
    vec2 ndcXY = uv * 2.0 - 1.0;
    float ndcZ = (ScreenAndTime.w > 0.5) ? rawDepth : (rawDepth * 2.0 - 1.0);
    vec4 clip = vec4(ndcXY, ndcZ, 1.0);
    vec4 world = InvViewProj * clip;
    return world.xyz / max(abs(world.w), 1e-6);
}

float getTerrainSpan(int idx) {
    if (idx == 0) return TerrainSpans.x;
    if (idx == 1) return TerrainSpans.y;
    if (idx == 2) return TerrainSpans.z;
    return TerrainSpans.w;
}

float getTerrainDrop(int idx) {
    if (idx == 0) return TerrainDrops.x;
    if (idx == 1) return TerrainDrops.y;
    if (idx == 2) return TerrainDrops.z;
    return TerrainDrops.w;
}

// Bilinearly sampled terrain elevation relative to blast originY (blocks)
float sampleLocalTerrainY(vec2 pXZ, int blastIdx, float halfSpan) {
    vec2 hUv = clamp(pXZ / (2.0 * max(halfSpan, 4.0)) + 0.5, 0.008, 0.992);
    vec4 hSample = texture(TerrainSampler, hUv);
    float enc;
    if (blastIdx == 0) enc = hSample.r;
    else if (blastIdx == 1) enc = hSample.g;
    else if (blastIdx == 2) enc = hSample.b;
    else enc = hSample.a;
    return (enc * 2.0 - 1.0) * TERRAIN_HEIGHT_RANGE;
}

vec2 intersectBox(vec3 rd, vec3 bMin, vec3 bMax) {
    vec3 invRd = 1.0 / mix(rd, vec3(1e-5), lessThan(abs(rd), vec3(1e-5)));
    vec3 t0 = bMin * invRd;
    vec3 t1 = bMax * invRd;
    vec3 tSmall = min(t0, t1);
    vec3 tBig = max(t0, t1);
    float tNear = max(max(tSmall.x, tSmall.y), tSmall.z);
    float tFar = min(min(tBig.x, tBig.y), tBig.z);
    return vec2(tNear, tFar);
}

// True 3D trilinear lookup into 24x12x24 door-seeping voxel volume packed horizontally as 288x24 RGBA8
float sampleGasVoxelTrilinear(vec3 uvw, int slot) {
    if (any(lessThan(uvw, vec3(0.0))) || any(greaterThan(uvw, vec3(1.0)))) {
        return 0.0;
    }
    const float SLICES = 12.0;
    float yF = clamp(uvw.y * (SLICES - 1.0), 0.0, SLICES - 1.0);
    float y0 = floor(yF);
    float y1 = min(SLICES - 1.0, y0 + 1.0);
    float fy = fract(yF);

    // Clamp X inside each 24-texel slice so bilinear filtering NEVER bleeds across adjacent Y-slices!
    float localU = clamp(uvw.x, 0.5 / 24.0, 23.5 / 24.0);
    float v = clamp(uvw.z, 0.5 / 24.0, 23.5 / 24.0);
    vec4 s0 = texture(GasVolumeSampler, vec2((y0 + localU) / SLICES, v));
    vec4 s1 = texture(GasVolumeSampler, vec2((y1 + localU) / SLICES, v));
    float d0 = (slot == 0) ? s0.r : s0.g;
    float d1 = (slot == 0) ? s1.r : s1.g;
    return mix(d0, d1, fy);
}

// --- Volumetric SDF density evaluators (returns vec2(density, condensationOrSpecial)) ---

vec2 sampleMushroomVolume(
        vec3 p, float capY, float majorR, float minorR, float plumeScale,
        float ageSec, bool surfaceContact, int blastIdx, float terrainSpan, bool cheapShadow) {

    float rHoriz = length(p.xz);
    float invScale = 1.0 / max(1.8, minorR * 0.62);

    // 1. Churning toroidal mushroom cap
    vec2 qCap = vec2(rHoriz - majorR, p.y - capY);
    float capEllip = length(vec2(qCap.x, qCap.y * 1.15)) - minorR * 1.18;
    float crown = length(vec3(p.x * 0.85, (p.y - (capY + minorR * 0.15)) * 1.18, p.z * 0.85))
            - (majorR + minorR * 0.42);
    float capD = smin(capEllip, crown, minorR * 0.55);

    // 2. Flared suction stem + terrain-hugging downhill-rolling base surge!
    float d = capD;
    float localGroundY = 0.0;
    float hAboveGround = p.y;
    bool inSurgeZone = false;

    if (surfaceContact) {
        localGroundY = sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
        hAboveGround = p.y - localGroundY;

        float stemBottom = min(0.0, localGroundY) - 2.0;
        float stemFrac = clamp((p.y - stemBottom) / max(capY - stemBottom, 1.0), 0.0, 1.0);
        float waist = 1.0 - 0.36 * sin(stemFrac * 3.14159);
        float stemR = max(1.1, majorR * 0.34 * waist + (1.0 - stemFrac) * minorR * 0.32);
        float stemVert = max(stemBottom - p.y, p.y - capY);
        float stemD = max(rHoriz - stemR, stemVert);
        d = smin(d, stemD, minorR * 0.55);

        // 3. Terrain-hugging base surge: accelerates downhill into valleys, slowed by steep hills!
        float surgeAge = min(ageSec, 16.0);
        float baseSurgeR = majorR * 0.85 + surgeAge * (2.1 + 0.85 * sqrt(plumeScale));
        float downhillGain = clamp(-localGroundY * 1.20, 0.0, 28.0);
        float uphillDrag = clamp(localGroundY * 0.58, 0.0, 16.0);
        float effectiveSurgeR = max(majorR * 0.65, baseSurgeR + downhillGain - uphillDrag);

        float surgeTube = max(1.8, minorR * 0.44);
        // Downhill valleys stay dusty slightly longer as the dense cloud pools and dissipates
        float extraLife = clamp(-localGroundY * 0.25, 0.0, 5.0);
        float surgeFade = clamp(1.0 - max(0.0, ageSec - (8.0 + extraLife)) / 14.0, 0.0, 1.0);
        if (surgeFade > 0.02) {
            // Hugging the REAL sloped terrain height (hAboveGround = p.y - localGroundY)!
            float surgeD = length(vec2(max(0.0, rHoriz - effectiveSurgeR * 0.68), (hAboveGround - surgeTube * 0.55) * 1.45))
                    - surgeTube;
            surgeD += (1.0 - surgeFade) * surgeTube * 1.45;
            if (surgeD < capD && hAboveGround < surgeTube * 2.4) {
                inSurgeZone = true;
            }
            d = smin(d, surgeD, surgeTube * 0.55);
        }
    }

    // 4. Rolling 3D FBM advection (toroidal roll in cap, outward downhill roll in surge, updraft in stem!)
    float rollSpeed = 0.28 / max(0.7, sqrt(plumeScale));
    vec2 radialDir = rHoriz > 1e-3 ? (p.xz / rHoriz) : vec2(1.0, 0.0);
    vec3 advect;
    if (p.y > capY - minorR * 1.2) {
        float distRing = max(0.5, length(qCap));
        float tangR = qCap.y / distRing;
        float tangY = -qCap.x / distRing;
        advect = vec3(radialDir.x * tangR, tangY, radialDir.y * tangR) * (ageSec * rollSpeed * 2.2);
    } else if (inSurgeZone && rHoriz > majorR * 0.45) {
        // Outward-rolling pyroclastic dust billows rushing along the terrain slope!
        float slopeBias = clamp(-localGroundY * 0.05, -0.35, 0.65);
        advect = vec3(-radialDir.x, slopeBias, -radialDir.y) * (ageSec * rollSpeed * 3.8);
    } else {
        advect = vec3(0.0, -ageSec * rollSpeed * 3.2, 0.0);
    }

    vec3 nCoord = p * invScale + advect;
    float n = cheapShadow ? fbm2(nCoord) : fbm3(nCoord);
    float disp = (n - 0.46) * minorR * 1.15;
    float finalD = d - disp;

    float softEdge = max(0.85, minorR * 0.40);
    float smokeDensity = smoothstep(0.0, 1.0, clamp(-finalD / softEdge, 0.0, 1.0));
    smokeDensity *= (0.55 + 0.65 * n);

    // 5. Crisp white Wilson condensation collar
    float collarDensity = 0.0;
    if (!cheapShadow && plumeScale >= 1.8 && ageSec > 1.0 && ageSec < 12.0) {
        float collarEnv = smoothstep(1.0, 2.5, ageSec) * (1.0 - smoothstep(7.5, 12.0, ageSec));
        float collarR = majorR * 1.18;
        float collarY = capY * 0.72;
        float collarTube = max(0.9, minorR * 0.24);
        float cDist = length(vec2(rHoriz - collarR, (p.y - collarY) * 2.3)) - collarTube;
        float cNoise = (n - 0.45) * collarTube * 0.7;
        collarDensity = smoothstep(0.0, 1.0, clamp(-(cDist - cNoise) / (collarTube * 0.8), 0.0, 1.0)) * collarEnv * 0.55;
    }

    return vec2(smokeDensity, collarDensity);
}

float sampleDustColumnVolume(
        vec3 p, float capY, float majorR, float ageSec, float plumeScale,
        bool surfaceContact, int blastIdx, float terrainSpan, bool cheapShadow) {

    float localGroundY = surfaceContact ? sampleLocalTerrainY(p.xz, blastIdx, terrainSpan) : 0.0;
    float hAbove = p.y - localGroundY;

    float r = max(1.6, majorR * 1.25);
    float h = max(2.2, capY * 1.15);
    vec3 center = vec3(0.0, h * 0.52, 0.0);
    vec3 q = (p - center) / vec3(r, h * 0.58, r);
    float d = (length(q) - 1.0) * min(r, h * 0.58);

    // Terrain-hugging downhill dust skirt for ground-contact conventional bursts
    if (surfaceContact) {
        float rHoriz = length(p.xz);
        float skirtR = r * 1.15 + min(ageSec, 6.0) * 1.3 + clamp(-localGroundY * 0.9, 0.0, 12.0);
        float skirtTube = max(1.0, r * 0.36);
        float skirtD = length(vec2(max(0.0, rHoriz - skirtR * 0.65), (hAbove - skirtTube * 0.5) * 1.5)) - skirtTube;
        d = smin(d, skirtD, skirtTube * 0.5);
    }

    float invScale = 1.0 / max(1.0, r * 0.55);
    vec3 nCoord = p * invScale + vec3(0.0, -ageSec * 0.9, 0.0);
    float n = cheapShadow ? fbm2(nCoord) : fbm3(nCoord);
    float finalD = d - (n - 0.45) * r * 0.78;
    float dens = smoothstep(0.0, 1.0, clamp(-finalD / max(0.6, r * 0.42), 0.0, 1.0));
    return dens * (0.52 + 0.65 * n);
}

float sampleNapalmVolume(
        vec3 p, float capY, float majorR, float ageSec,
        int blastIdx, float terrainSpan, bool cheapShadow) {

    float localGroundY = sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
    float hAbove = p.y - localGroundY;

    float spread = max(4.5, majorR * 1.85) + clamp(-localGroundY * 0.5, 0.0, 8.0);
    float height = max(6.0, min(28.0, capY * 0.85 + ageSec * 1.1));
    float yFrac = clamp(hAbove / height, 0.0, 1.0);
    float radAtY = spread * (1.0 - 0.25 * yFrac);
    float rHoriz = length(p.xz);
    float d = max(rHoriz - radAtY, max(-hAbove - 0.8, hAbove - height));

    float invScale = 1.0 / max(2.0, spread * 0.35);
    vec3 nCoord = p * invScale + vec3(0.0, -ageSec * 0.75, 0.0);
    float n = cheapShadow ? fbm2(nCoord) : fbm3(nCoord);
    float finalD = d - (n - 0.44) * spread * 0.48;
    float dens = smoothstep(0.0, 1.0, clamp(-finalD / max(1.2, spread * 0.25), 0.0, 1.0));
    dens *= smoothstep(1.0, 0.72, yFrac);
    return dens * (0.65 + 0.55 * n);
}

float sampleToxicGasVolume(
        vec3 p, float ageSec, float plumeScale,
        int blastIdx, float terrainSpan, bool cheapShadow) {

    // Heavy sinking gas hugs real terrain and pours downhill into valleys & ravines!
    float localGroundY = sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
    float hAbove = p.y - localGroundY;

    float downhillGain = clamp(-localGroundY * 1.15, 0.0, 18.0);
    float uphillDrag = clamp(localGroundY * 0.55, 0.0, 10.0);
    float spread = clamp(5.0 + plumeScale * 4.5 + ageSec * 1.05 + downhillGain - uphillDrag, 4.5, 32.0);
    float thickness = 4.6 + 1.4 * min(1.0, ageSec * 0.25) + clamp(-localGroundY * 0.14, 0.0, 3.0);

    float rHoriz = length(p.xz);
    float radial = smoothstep(spread, spread * 0.30, rHoriz);
    float vert = smoothstep(-2.2, 0.35, hAbove) * smoothstep(thickness, thickness * 0.15, hAbove);
    if (radial * vert < 0.01) {
        return 0.0;
    }
    vec2 radialDir = rHoriz > 1e-3 ? (p.xz / rHoriz) : vec2(1.0, 0.0);
    vec3 nCoord = p * 0.19 - vec3(radialDir.x * ageSec * 0.28, ageSec * 0.05, radialDir.y * ageSec * 0.28);
    float n = cheapShadow ? fbm2(nCoord) : fbm3(nCoord);
    float billows = smoothstep(0.24, 0.78, n);
    float valleyPool = 1.0 + clamp(-localGroundY * 0.05, 0.0, 0.55);
    return radial * vert * (0.42 + 0.75 * billows) * valleyPool;
}

float sampleWpBurstVolume(vec3 p, float majorR, float ageSec, bool cheapShadow) {
    float r = max(4.0, majorR * 1.4 + min(ageSec, 6.0) * 1.1);
    float d = length(p) - r;
    vec3 nCoord = p * (1.0 / max(2.0, r * 0.45)) + vec3(0.0, -ageSec * 0.35, 0.0);
    float n = cheapShadow ? fbm2(nCoord) : fbm3(nCoord);
    float finalD = d - (n - 0.44) * r * 0.65;
    return smoothstep(0.0, 1.0, clamp(-finalD / max(1.0, r * 0.45), 0.0, 1.0)) * (0.55 + 0.55 * n);
}

void main() {
    vec2 uv = texCoord;
    vec2 centered = uv - 0.5;
    float aspect = ScreenAndTime.x / max(ScreenAndTime.y, 1.0);
    vec2 aspectDelta = vec2(centered.x * aspect, centered.y);
    float radialDist = length(aspectDelta);
    vec2 radialDir = radialDist > 1e-4 ? (aspectDelta / radialDist) : vec2(0.0);

    // Exact camera world ray & scene depth (reversed-Z: sky = 0.0, near = 1.0)
    float rawDepth = texture(DepthSampler, uv).r;
    bool hasSceneHit = rawDepth > 0.00001;
    vec3 pNear = reconstructRelWorldPos(uv, 0.8);
    vec3 pFar = reconstructRelWorldPos(uv, 0.1);
    vec3 rd = normalize(pFar - pNear);
    vec3 hitRel = hasSceneHit ? reconstructRelWorldPos(uv, rawDepth) : (rd * 1200.0);
    float sceneDist = hasSceneHit ? length(hitRel) : 1200.0;

    int blastCount = int(ShockwaveAndCounts.z + 0.5);
    float dayLight = ShockwaveAndCounts.w;
    vec3 sunDir = normalize(SunAndAmbient.xyz);

    // 1. 3D World-Space Shockwave Air-Refraction
    vec2 refractUv = uv;
    float shockMistAccum = 0.0;
    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 5;
        vec4 b0 = Blasts[base];
        vec4 b3 = Blasts[base + 3];
        vec4 b4 = Blasts[base + 4];
        int style = int(b0.w + 0.5) & 15;
        float shockR = b3.z;
        float shockMaxR = b3.w;

        if (style != 4 && shockR > 2.0 && shockR < shockMaxR && b4.x > 0.45) {
            vec2 hit = intersectSphere(rd, b0.xyz, shockR);
            float tShell = hit.x > 0.2 ? hit.x : hit.y;
            if (tShell > 0.2 && tShell < sceneDist && hit.y > 0.0) {
                vec3 shellP = rd * tShell;
                vec3 shellN = normalize(shellP - b0.xyz);
                float grazing = 1.0 - abs(dot(shellN, -rd));
                float rim = pow(clamp(grazing, 0.0, 1.0), 3.0);
                float progress = shockR / max(shockMaxR, 1.0);
                float fade = (1.0 - progress) * (1.0 - progress);
                vec2 bend = (shellN.xy) * rim * fade * 0.012;
                refractUv = clamp(refractUv + bend, 0.001, 0.999);
                shockMistAccum += rim * fade * (style == 1 ? 0.26 : 0.14);
            }
        }
    }

    // 2. Screen-space shockwave camera ripple
    float rippleStrength = ShockwaveAndCounts.x;
    float rippleProg = ShockwaveAndCounts.y;
    if (rippleStrength > 0.005 && rippleProg < 1.0) {
        float ringRadius = rippleProg * 1.15;
        float ringWidth = 0.09 + 0.05 * rippleProg;
        float ring = exp(-pow((radialDist - ringRadius) / ringWidth, 2.0));
        float wave = sin((radialDist - ringRadius) * 42.0) * ring * rippleStrength * (1.0 - rippleProg);
        refractUv = clamp(refractUv + vec2(radialDir.x / aspect, radialDir.y) * wave * 0.028, 0.001, 0.999);
    }

    // 3. Base scene color + concussion blur / chromatic split
    float blur = FlashAndBlur.z;
    vec3 col;
    if (blur > 0.005) {
        float t = ScreenAndTime.z;
        float blurScale = blur * 0.018;
        vec2 wobble = vec2(sin(t * 9.5), cos(t * 7.3)) * (blur * 0.006);

        vec3 accum = texture(InSampler, refractUv).rgb * 0.34;
        accum += texture(InSampler, clamp(refractUv + centered * blurScale * 1.0 + wobble, 0.001, 0.999)).rgb * 0.20;
        accum += texture(InSampler, clamp(refractUv - centered * blurScale * 1.0 - wobble, 0.001, 0.999)).rgb * 0.20;
        accum += texture(InSampler, clamp(refractUv + centered * blurScale * 2.2, 0.001, 0.999)).rgb * 0.13;
        accum += texture(InSampler, clamp(refractUv - centered * blurScale * 2.2, 0.001, 0.999)).rgb * 0.13;

        float ca = blur * 0.0045;
        float rCh = texture(InSampler, clamp(refractUv + vec2(ca, 0.0), 0.001, 0.999)).r;
        float bCh = texture(InSampler, clamp(refractUv - vec2(ca, 0.0), 0.001, 0.999)).b;
        col = mix(accum, vec3(rCh, accum.g, bCh), 0.35 * blur);

        float lum = dot(col, LUMA);
        col = mix(col, vec3(lum), clamp(blur * 0.45, 0.0, 0.55));
        float vig = 1.0 - smoothstep(0.32, 0.88, radialDist);
        col *= mix(1.0 - blur * 0.38, 1.0, vig);
    } else {
        col = texture(InSampler, refractUv).rgb;
    }

    // 4. Dynamic 3D Global Illumination (Terrain, Cliffs, Water & Structures) + Aerial Atmospheric Glow
    float nightBoost = mix(2.25, 1.05, clamp(dayLight, 0.24, 1.0));
    vec3 surfN = vec3(0.0, 1.0, 0.0);
    bool hasValidNormal = false;
    if (hasSceneHit) {
        vec3 dpx = dFdx(hitRel);
        vec3 dpy = dFdy(hitRel);
        float maxEdge = max(length(dpx), length(dpy));
        // Ignore silhouette depth jumps so block edges never spark bright normal artifacts
        if (maxEdge < max(1.8, sceneDist * 0.045)) {
            vec3 nCross = cross(dpx, dpy);
            float nLen = length(nCross);
            if (nLen > 1e-5) {
                surfN = nCross / nLen;
                if (dot(surfN, -rd) < 0.0) {
                    surfN = -surfN;
                }
                hasValidNormal = true;
            }
        }
    }

    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 5;
        vec4 b0 = Blasts[base];
        vec4 b1 = Blasts[base + 1];
        vec4 b4 = Blasts[base + 4];
        int style = int(b0.w + 0.5) & 15;
        float plumeScale = b4.x;
        float fbStr = b4.z;
        float skyGlow = b4.w;
        float lightPower = max(fbStr, skyGlow * 0.85);
        if (style == 3 || lightPower < 0.01) continue;

        vec3 lightPos = b0.xyz + vec3(0.0, style == 4 ? 0.0 : max(1.5, min(b1.x * 0.55, b1.w * 1.1 + 2.0)), 0.0);

        // 4a. World-space diffuse + bounce illumination across surrounding terrain, water & buildings
        if (hasSceneHit) {
            vec3 toLight = lightPos - hitRel;
            float dist = length(toLight);
            if (style == 4) {
                float range = max(260.0, Blasts[base + 3].w * 1.1);
                float atten = exp(-dist / range) * skyGlow * 0.48 * nightBoost;
                col += vec3(0.34, 0.58, 1.0) * atten * (0.42 + 0.58 * col);
            } else {
                float range = max(34.0, b1.w * 15.0 + plumeScale * 26.0);
                float normD = dist / range;
                float atten = (1.0 / (1.0 + pow(normD, 1.75) * 2.2)) * exp(-normD * 0.55) * lightPower;
                float facing = hasValidNormal
                        ? (0.42 + 0.58 * max(0.0, dot(surfN, toLight / max(dist, 0.01))))
                        : 0.78;
                // Incandescent white-gold near ground zero cooling to fiery orange-amber across distant slopes
                vec3 innerCol = (style == 2) ? vec3(1.0, 0.56, 0.18) : vec3(1.0, 0.90, 0.64);
                vec3 outerCol = (style == 2) ? vec3(0.95, 0.30, 0.06) : vec3(1.0, 0.48, 0.14);
                vec3 fireCol = mix(innerCol, outerCol, clamp(normD * 1.15, 0.0, 1.0));
                col += fireCol * (atten * facing * 1.30 * nightBoost) * (0.46 + 0.54 * col);
            }
        }

        // 4b. Volumetric atmospheric Mie-scattering glow in the air & sky around the detonation
        if (style != 4) {
            float tLight = dot(lightPos, rd);
            if (tLight > -8.0) {
                float airRange = max(26.0, b1.w * 13.0 + plumeScale * 24.0);
                float tSample = clamp(tLight, 0.0, sceneDist);
                float perpDist = length(rd * tSample - lightPos);
                // Occlude the sky/air glow cleanly if solid terrain/walls sit closer than the blast
                float depthVis = hasSceneHit
                        ? smoothstep(-airRange * 0.35, airRange * 0.45, sceneDist - max(0.0, tLight))
                        : 1.0;
                float innerFlare = exp(-perpDist / max(3.5, airRange * 0.18));
                float outerAir = exp(-perpDist / max(12.0, airRange * 0.95));
                vec3 airCol = (style == 2)
                        ? (vec3(1.0, 0.52, 0.14) * innerFlare * 0.55 + vec3(0.95, 0.32, 0.08) * outerAir * 0.28)
                        : (vec3(1.0, 0.92, 0.70) * innerFlare * 0.62 + vec3(1.0, 0.52, 0.16) * outerAir * 0.34);
                col += airCol * (lightPower * depthVis * nightBoost);
            }
        }
    }

    if (shockMistAccum > 0.005) {
        col = mix(col, vec3(0.92, 0.96, 1.0), clamp(shockMistAccum, 0.0, 0.32));
    }

    // 5. TRUE 3D VOLUMETRIC RAYMARCHING WITH TERRAIN-FOLLOWING DOWNHILL FLOW!
    float jitter = ign(gl_FragCoord.xy + fract(ScreenAndTime.z) * 19.7);

    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 5;
        vec4 b0 = Blasts[base];
        vec4 b1 = Blasts[base + 1];
        vec4 b2 = Blasts[base + 2];
        vec4 b3 = Blasts[base + 3];
        vec4 b4 = Blasts[base + 4];

        int packed = int(b0.w + 0.5);
        int style = packed & 15;
        bool maritime = (packed & 16) != 0;
        bool surfaceContact = (packed & 32) != 0;

        float capY = b1.x;
        float majorR = b1.y;
        float minorR = b1.z;
        float fbR = b1.w;
        vec3 dustCol = b2.rgb;
        float coreHeat = b2.a;
        float ageSec = b3.x;
        float plumeScale = b4.x;
        float globalFade = b4.y;
        float fbStrength = b4.z;
        float skyGlow = b4.w;
        float terrainSpan = getTerrainSpan(i);
        float minDrop = getTerrainDrop(i); // <= 0, captures deepest valley below origin!

        if (globalFade <= 0.005) continue;

        // Style 4: High-altitude EMP volumetric upper-atmosphere auroral curtains
        if (style == 4) {
            if (skyGlow > 0.015) {
                float distToOrigin = length(b0.xyz);
                if (distToOrigin < sceneDist && abs(rd.y) > 0.04) {
                    float tPlane = b0.y / rd.y;
                    if (tPlane > 10.0 && tPlane < sceneDist) {
                        vec3 hitP = rd * tPlane - b0.xyz;
                        float rPlane = length(hitP.xz);
                        float auroraR = 140.0 + min(180.0, ageSec * 22.0);
                        float env = exp(-pow(rPlane / auroraR, 1.8));
                        if (env > 0.01) {
                            float nA = fbm3(vec3(hitP.xz * 0.018, ageSec * 0.22));
                            float nB = fbm2(vec3(hitP.xz * 0.036 + 7.1, -ageSec * 0.30));
                            float curtain = smoothstep(0.28, 0.78, nA * 0.7 + nB * 0.3);
                            vec3 auroraCol = mix(vec3(0.28, 0.58, 1.0), vec3(0.62, 0.36, 1.0), nB);
                            col += auroraCol * (env * curtain * skyGlow * 0.62);
                        }
                    }
                }
            }
            continue;
        }

        // Tight bounding sphere (expanded downward by minDrop so downhill valleys are never clipped!)
        vec3 boundCenter;
        float boundR;
        if (style == 1) {
            if (surfaceContact) {
                float downhillMax = clamp(-minDrop * 1.2, 0.0, 28.0);
                float surgeR = majorR * 0.85 + min(ageSec, 16.0) * (2.1 + 0.85 * sqrt(plumeScale)) + downhillMax + minorR * 1.4;
                float topY = capY + minorR * 2.4;
                float botY = min(-3.0, minDrop - 3.0);
                float midY = 0.5 * (topY + botY);
                boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
                boundR = max((topY - botY) * 0.62, max(majorR + minorR * 2.6, surgeR * 0.96));
            } else {
                boundCenter = b0.xyz + vec3(0.0, capY, 0.0);
                boundR = majorR + minorR * 2.5;
            }
        } else if (style == 3) {
            float spread = clamp(5.0 + plumeScale * 4.5 + ageSec * 1.05 + clamp(-minDrop * 1.15, 0.0, 18.0), 5.0, 32.0);
            float midY = 0.5 * (7.0 + minDrop);
            boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
            boundR = max(spread + 4.0, (10.0 - minDrop) * 0.7);
        } else if (style == 2) {
            float spread = max(4.5, majorR * 1.85) + clamp(-minDrop * 0.5, 0.0, 8.0);
            float height = max(6.0, min(28.0, capY * 0.85 + ageSec * 1.1));
            float midY = 0.5 * (height + minDrop);
            boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
            boundR = max(spread * 1.35, (height - minDrop) * 0.72);
        } else if (style == 5) {
            float r = max(4.0, majorR * 1.4 + min(ageSec, 6.0) * 1.1);
            boundCenter = b0.xyz;
            boundR = r * 1.6;
        } else {
            float r = max(1.6, majorR * 1.25) + (surfaceContact ? (min(ageSec, 6.0) * 1.3 + clamp(-minDrop * 0.9, 0.0, 12.0)) : 0.0);
            float h = max(2.2, capY * 1.15);
            float botY = surfaceContact ? min(-2.0, minDrop - 2.0) : -r;
            boundCenter = b0.xyz + vec3(0.0, 0.5 * (h + botY), 0.0);
            boundR = max(r * 1.45, (h - botY) * 0.75);
        }

        vec2 hit = intersectSphere(rd, boundCenter, boundR);
        float tMin = max(0.25, hit.x);
        float tMax = min(sceneDist, hit.y);
        if (tMin >= tMax) {
            continue;
        }

        const int STEPS = 26;
        float marchLen = tMax - tMin;
        float dt = marchLen / float(STEPS);
        float t = tMin + dt * jitter;

        vec3 accumLight = vec3(0.0);
        float transmittance = 1.0;

        vec3 fireCenterLocal = vec3(0.0, style == 1 ? min(capY * 0.72, max(fbR * 0.8, capY * 0.45)) : max(0.8, fbR * 0.55), 0.0);
        float heatR = max(2.0, max(fbR * 1.35, majorR * 1.15));

        vec3 baseAlbedo;
        if (style == 3) {
            baseAlbedo = vec3(0.58, 0.74, 0.24);
        } else if (style == 2) {
            baseAlbedo = vec3(0.11, 0.11, 0.12);
        } else if (style == 5 || maritime) {
            baseAlbedo = vec3(0.93, 0.96, 0.99);
        } else {
            baseAlbedo = mix(dustCol * 0.76, vec3(0.36, 0.34, 0.33), style == 1 ? 0.48 : 0.35);
        }

        float densityScale = (style == 3) ? 0.36
                : (style == 2 ? (1.25 / max(1.0, sqrt(boundR * 0.12)))
                : (1.55 / max(1.0, pow(boundR * 0.08, 0.55))));

        for (int s = 0; s < STEPS; s++) {
            if (transmittance < 0.03) {
                break;
            }
            vec3 p = rd * t - b0.xyz;

            float dens = 0.0;
            float collar = 0.0;
            if (style == 1) {
                vec2 mv = sampleMushroomVolume(p, capY, majorR, minorR, plumeScale, ageSec, surfaceContact, i, terrainSpan, false);
                dens = mv.x;
                collar = mv.y;
            } else if (style == 3) {
                dens = sampleToxicGasVolume(p, ageSec, plumeScale, i, terrainSpan, false);
            } else if (style == 2) {
                dens = sampleNapalmVolume(p, capY, majorR, ageSec, i, terrainSpan, false);
            } else if (style == 5) {
                dens = sampleWpBurstVolume(p, majorR, ageSec, false);
            } else {
                dens = sampleDustColumnVolume(p, capY, majorR, ageSec, plumeScale, surfaceContact, i, terrainSpan, false);
            }

            float totalDens = (dens + collar) * globalFade;
            if (totalDens > 0.008) {
                float depthEdge = clamp((sceneDist - t) / max(0.8, dt * 1.4), 0.0, 1.0);
                totalDens *= depthEdge;

                float shadowStep = max(1.4, boundR * 0.10);
                vec3 pSun = p + sunDir * shadowStep;
                float sunDens = 0.0;
                if (style == 1) {
                    sunDens = sampleMushroomVolume(pSun, capY, majorR, minorR, plumeScale, ageSec, surfaceContact, i, terrainSpan, true).x;
                } else if (style == 3) {
                    sunDens = sampleToxicGasVolume(pSun, ageSec, plumeScale, i, terrainSpan, true);
                } else if (style == 2) {
                    sunDens = sampleNapalmVolume(pSun, capY, majorR, ageSec, i, terrainSpan, true);
                } else if (style == 5) {
                    sunDens = sampleWpBurstVolume(pSun, majorR, ageSec, true);
                } else {
                    sunDens = sampleDustColumnVolume(pSun, capY, majorR, ageSec, plumeScale, surfaceContact, i, terrainSpan, true);
                }

                float sunTrans = exp(-sunDens * 2.1);
                float cosSun = dot(rd, sunDir);
                float phase = 0.78 + 0.28 * pow(max(0.0, cosSun), 3.0);

                vec3 sunCol = vec3(1.05, 0.98, 0.90) * dayLight;
                vec3 ambCol = vec3(0.30, 0.34, 0.42) * dayLight;
                vec3 litAlbedo = mix(baseAlbedo, vec3(0.96, 0.98, 1.0), clamp(collar / max(dens + collar, 0.001), 0.0, 1.0));
                if (style == 1 && surfaceContact && !maritime) {
                    float localGroundY = sampleLocalTerrainY(p.xz, i, terrainSpan);
                    float hAbove = p.y - localGroundY;
                    if (hAbove < minorR * 1.1) {
                        litAlbedo = mix(dustCol * 0.88, litAlbedo, clamp(hAbove / max(1.0, minorR * 1.1), 0.0, 1.0));
                    }
                }
                vec3 sampleColor = litAlbedo * (ambCol + sunCol * sunTrans * phase * 1.15);

                if (style != 3 && style != 5) {
                    float dFire = length(p - fireCenterLocal);
                    float glow = coreHeat * exp(-dFire / heatR);
                    if (style == 2) {
                        float localGroundY = sampleLocalTerrainY(p.xz, i, terrainSpan);
                        float hAbove = max(0.0, p.y - localGroundY);
                        float fireBase = exp(-hAbove / 3.8) * exp(-length(p.xz) / max(4.0, majorR * 1.8));
                        glow = max(glow * 0.6, fireBase * (0.85 * globalFade));
                    }
                    if (maritime) {
                        glow *= 0.48;
                    }
                    float crackBoost = 0.55 + 0.75 * (1.0 - clamp(dens, 0.0, 1.0));
                    vec3 blackbody = vec3(
                            1.0,
                            clamp(0.28 + glow * 0.72, 0.0, 1.0),
                            clamp(0.04 + max(0.0, glow - 0.48) * 1.65, 0.0, 1.0)
                    );
                    sampleColor += blackbody * (glow * crackBoost * (style == 1 ? 2.4 : 1.7));
                }

                float stepAlpha = 1.0 - exp(-totalDens * densityScale * dt);
                accumLight += transmittance * sampleColor * stepAlpha;
                transmittance *= (1.0 - stepAlpha);
            }

            t += dt;
        }

        col = col * transmittance + accumLight;

        // Soft volumetric fireball bloom core
        if (style != 3 && style != 5 && fbStrength > 0.01 && fbR > 0.5) {
            vec3 fbCenter = b0.xyz + fireCenterLocal;
            float tFb = dot(fbCenter, rd);
            if (tFb > 0.2 && tFb < sceneDist) {
                float perpDist = length(rd * tFb - fbCenter);
                float normD = perpDist / max(0.8, fbR * 1.65);
                if (normD < 2.2) {
                    float halo = exp(-normD * normD * 1.8) * fbStrength * (maritime ? 0.55 : 0.95);
                    float core = exp(-normD * normD * 7.5) * fbStrength;
                    vec3 fbCol = vec3(1.0, 0.56, 0.16) * halo + vec3(1.0, 0.96, 0.84) * core;
                    col += fbCol * (0.35 + 0.65 * transmittance);
                }
            }
        }
    }

    // 5b. INDOOR/OUTDOOR DOOR-SEEPING 3D VOXEL GAS & TACTICAL SMOKE VOLUMES
    for (int gi = 0; gi < 2; gi++) {
        int gBase = gi * 3;
        vec4 g0 = GasVolumes[gBase];     // relMin.xyz, fade
        vec4 g1 = GasVolumes[gBase + 1]; // worldSize.xyz, active
        vec4 g2 = GasVolumes[gBase + 2]; // color.rgb, slot
        if (g1.w < 0.5 || g0.w <= 0.005) {
            continue;
        }
        vec3 bMin = g0.xyz;
        vec3 bMax = g0.xyz + g1.xyz;
        vec2 hit = intersectBox(rd, bMin, bMax);
        float tMin = max(0.05, hit.x);
        float tMax = min(sceneDist, hit.y);
        if (tMin >= tMax) {
            continue;
        }

        const int GSTEPS = 24;
        float dt = (tMax - tMin) / float(GSTEPS);
        float t = tMin + dt * jitter;
        vec3 accum = vec3(0.0);
        float trans = 1.0;
        vec3 invSize = 1.0 / max(g1.xyz, vec3(1.0));
        vec3 gasCol = g2.rgb;
        float gFade = g0.w;
        float timeAnim = ScreenAndTime.z;

        for (int s = 0; s < GSTEPS; s++) {
            if (trans < 0.03) {
                break;
            }
            vec3 wp = rd * t;
            vec3 uvw = (wp - bMin) * invSize;
            float baseD = sampleGasVoxelTrilinear(uvw, gi);
            if (baseD > 0.015) {
                // Animated organic billowing detail layered inside the exact door-respecting voxel mask!
                vec3 nPos = (wp - bMin) * 0.24 + vec3(timeAnim * 0.16, -timeAnim * 0.09, timeAnim * 0.12);
                float n = fbm2(nPos);
                float d = baseD * (0.78 + 0.45 * n) * gFade;
                float depthEdge = clamp((sceneDist - t) / max(0.35, dt * 1.1), 0.0, 1.0);
                d *= depthEdge;

                // Soft directional sun + height shading inside rooms/outdoors
                vec3 uvwSun = ((wp + sunDir * 2.2) - bMin) * invSize;
                float sunD = sampleGasVoxelTrilinear(uvwSun, gi);
                float sunLit = exp(-sunD * 1.7);
                vec3 litCol = gasCol * (vec3(0.42, 0.46, 0.52) + vec3(0.95, 0.94, 0.90) * sunLit * 0.85) * dayLight;

                // High optical extinction so tactical smoke genuinely blocks vision as solid cover!
                float stepAlpha = 1.0 - exp(-d * 1.48 * dt);
                accum += trans * litCol * stepAlpha;
                trans *= (1.0 - stepAlpha);
            }
            t += dt;
        }
        col = col * trans + accum;
    }

    // 6. Sky / ambient blast flash overexposure
    float skyFlash = FlashAndBlur.x;
    if (skyFlash > 0.005) {
        vec3 warmTint = vec3(1.0, 0.94, 0.82);
        vec3 empTint = vec3(0.68, 0.84, 1.0);
        vec3 flashTint = mix(warmTint, empTint, clamp(FlashAndBlur.w, 0.0, 1.0));
        col = col + flashTint * (skyFlash * 0.85);
        col = mix(col, flashTint, clamp(skyFlash * 0.45, 0.0, 0.72));
    }

    // 7. Retinal flash blindness
    float whiteout = FlashAndBlur.y;
    if (whiteout > 0.005) {
        vec3 white = vec3(1.0, 0.99, 0.96);
        vec3 afterimage = vec3(1.0, 0.86, 0.68);
        vec3 blindColor = mix(afterimage, white, clamp(whiteout * 1.4, 0.0, 1.0));
        float mixAmt = smoothstep(0.0, 0.85, whiteout);
        col = mix(col, blindColor, mixAmt);
    }

    // 8. Authentic CMOS/CCD ionizing radiation camera hits (sparse crisp pinpoint hits + grazing electron streaks).
    //    Uses a resolution-independent sparse tile grid with a hard density cap (<0.15% screen area even at ground zero)
    //    so radiation looks documentary-realistic without ever impairing visibility!
    float radIntensity = SunAndAmbient.w;
    if (radIntensity > 0.008) {
        vec2 res = max(ScreenAndTime.xy, vec2(1.0));
        float aspect = res.x / res.y;
        float pxScale = max(1.0, res.y / 1080.0);
        // Hard-capped per-tile hit probability: ~6 hits/frame at mild dose, capped at ~95 tiny hits at lethal ground zero
        float spawnProb = clamp(0.0022 + 0.042 * pow(radIntensity, 1.35), 0.0, 0.044);

        vec3 hitAccum = vec3(0.0);
        float hitAlpha = 0.0;

        for (int layer = 0; layer < 2; layer++) {
            float fl = float(layer);
            float shutter = floor(ScreenAndTime.z * 22.0 + fl * 0.5);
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

                // Keep hit center inset from tile border so streaks never clip against cell edges
                vec2 hitCenter = (tileId + vec2(0.18 + 0.64 * hX, 0.18 + 0.64 * hY)) * tileSize;
                vec2 d = (gl_FragCoord.xy - hitCenter) / pxScale;

                float mask = 0.0;
                if (hType < 0.72) {
                    // Razor-sharp 1-1.5px pinpoint photodiode hit
                    float r = 0.65 + 0.55 * hVal;
                    mask = exp(-dot(d, d) / (r * r));
                } else if (hType < 0.93) {
                    // Grazing Compton-electron / cosmic-ray micro-streak (1px wide, 3-9px long)
                    float angle = hAng * 6.2831853;
                    vec2 dir = vec2(cos(angle), sin(angle));
                    float halfLen = 1.6 + 3.2 * hVal;
                    float proj = clamp(dot(d, dir), -halfLen, halfLen);
                    float perpDistSq = dot(d - dir * proj, d - dir * proj);
                    float endFade = 1.0 - 0.35 * abs(proj) / max(halfLen, 0.01);
                    mask = exp(-perpDistSq / 0.42) * endFade;
                } else {
                    // Energetic gamma hit saturating a tiny 2px Bayer quad with faint micro-halo
                    float d2 = dot(d, d);
                    mask = clamp(exp(-d2 / 1.45) + 0.28 * exp(-d2 / 5.5), 0.0, 1.0);
                }

                if (mask > 0.04) {
                    // Crisp white core with subtle realistic CMOS Bayer tint (cool white / faint lavender / warm white)
                    vec3 tint = (hVal < 0.55)
                            ? vec3(0.93, 0.97, 1.0)
                            : ((hVal < 0.82) ? vec3(0.99, 0.92, 1.0) : vec3(1.0, 0.97, 0.91));
                    vec3 speckCol = mix(tint, vec3(1.0), smoothstep(0.35, 0.92, mask));
                    float strength = mask * (0.68 + 0.32 * hVal);
                    hitAccum = max(hitAccum, speckCol * strength);
                    hitAlpha = max(hitAlpha, strength);
                }
            }
        }

        if (hitAlpha > 0.01) {
            col = mix(col, max(col, hitAccum), clamp(hitAlpha * 0.92, 0.0, 0.95));
            col += hitAccum * 0.22;
        }

        // Ultra-subtle monochrome high-ISO sensor noise floor (no heavy haze or green wash)
        float fineNoise = hash31(vec3(floor(gl_FragCoord.xy), floor(ScreenAndTime.z * 24.0) * 0.19));
        col += vec3((fineNoise - 0.5) * radIntensity * 0.022);
    }

    col = col / (1.0 + max(vec3(0.0), col - 0.85) * 0.35);

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
