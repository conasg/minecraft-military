#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
// Blocks to land that another mod draws beyond the game's own. Below 1 there is none.
uniform sampler2D FarSampler;
uniform sampler2D TerrainSampler;
uniform sampler2D GasVolumeSampler;
uniform sampler2D NoiseSampler;
uniform sampler2D VoxelOccSampler;
// This file is compiled three times. With SMOKE_PASS it draws only the clouds, into a small picture: light in rgb
// and how much of the scene still shows through in a. With HEAT as well, it draws how hot they look to a thermal
// camera. Without either it draws everything else at full size and lays those pictures over it.
#ifndef SMOKE_PASS
uniform sampler2D SmokeSampler;
uniform sampler2D HeatSampler;
uniform sampler2D CleanSampler; // the scene before anything far away was drawn on it
// Depth without glass, water, particles or puffs of smoke. The passes that draw clouds get this as DepthSampler:
// a cloud that stopped at such things would have holes in their shape.
uniform sampler2D SolidDepthSampler;
#define CLOUD_DEPTH SolidDepthSampler
#else
#define CLOUD_DEPTH DepthSampler
#endif

// std140 layout matching BlastPostEffect.java (944 bytes total)
layout(std140) uniform BlastParams {
    mat4 InvViewProj;          // Camera-relative inverse (levelProj * viewRot)
    vec4 ScreenAndTime;        // xy = size, z = timeSec, w = isZZeroToOne (1 = [0,1], 0 = [-1,1])
    vec4 FlashAndBlur;         // x = skyFlash, y = retinalWhiteout, z = concussionBlur, w = empFlashTint
    vec4 ShockwaveAndCounts;   // x = rippleStrength, y = rippleProgress, z = activeBlastCount, w = dayLight
    vec4 SunAndAmbient;        // xyz = sunDir, w = radSpeckleIntensity [0..1]
    vec4 TerrainSpans;         // half-span in blocks for blasts 0..3
    vec4 TerrainDrops;         // min downhill drop in blocks (<= 0) for blasts 0..3
    vec4 VoxelOrigin;          // xyz = gridMinWorld - camPos, w = active (1 or 0)
    vec4 Blasts[28];           // 4 blasts x 7 vec4 each (b5 = fbCenterY, fbTempK, soot, no2; b6 = roll, flatten, phase, fbTurb)
    vec4 GasVolumes[12];       // 4 indoor door-seeping 3D voxel gas/smoke volumes x 3 vec4 each
    vec4 HeatJets[8];          // 4 exhaust jets x 2 vec4 (nozzle.xyz, radius; direction.xyz, length)
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float TERRAIN_HEIGHT_RANGE = 48.0;
// Farther than any blast is drawn (BlastPhysics.sightRangeBlocks)
const float SKY = 8000.0;
// From here on the game's own depth is too coarse to tell which of two things is nearer
const float COARSE = 900.0;

// Exposure box around the camera; must match BlastExposureGrid.java
const ivec3 VOX_DIMS = ivec3(64, 48, 64);
const float EXPOSURE_REACH = 32.0; // blocks from outdoors at which exposure hits 0 (ExposureField.MAX_REACH)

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

// How much of something this far away still shows through the haze
float throughHaze(float dist) {
    return exp(-max(dist - 250.0, 0.0) / 1500.0);
}

// How far away the clouds end here
float distanceAt(vec2 uv) {
    float depth = textureLod(CLOUD_DEPTH, uv, 0.0).r;
    float dist = depth > 0.00001 ? length(reconstructRelWorldPos(uv, depth)) : SKY;
    float far = textureLod(FarSampler, uv, 0.0).r;
    return far > 1.0 && dist > COARSE ? far : dist;
}

#ifndef SMOKE_PASS
// The small smoke picture at this pixel. Neighbours that looked at something nearer or farther count for little,
// so smoke behind a wall does not leak over its edge.
vec4 smokeWeights(vec2 uv, float sceneDist, vec2 size, out vec2 corner) {
    vec2 at = uv * size - 0.5;
    corner = floor(at);
    vec2 f = at - corner;
    vec4 w = vec4((1.0 - f.x) * (1.0 - f.y), f.x * (1.0 - f.y), (1.0 - f.x) * f.y, f.x * f.y);
    vec4 d = vec4(distanceAt((corner + vec2(0.5, 0.5)) / size), distanceAt((corner + vec2(1.5, 0.5)) / size),
            distanceAt((corner + vec2(0.5, 1.5)) / size), distanceAt((corner + vec2(1.5, 1.5)) / size));
    w = w / (0.03 + abs(d - sceneDist) / min(d, vec4(sceneDist))) + 1e-5;
    return w / (w.x + w.y + w.z + w.w);
}

vec4 blendTexels(sampler2D tex, vec2 corner, vec4 w) {
    ivec2 last = textureSize(tex, 0) - 1;
    ivec2 c = ivec2(corner);
    return texelFetch(tex, clamp(c, ivec2(0), last), 0) * w.x + texelFetch(tex, clamp(c + ivec2(1, 0), ivec2(0), last), 0) * w.y
            + texelFetch(tex, clamp(c + ivec2(0, 1), ivec2(0), last), 0) * w.z + texelFetch(tex, clamp(c + ivec2(1, 1), ivec2(0), last), 0) * w.w;
}
#endif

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
    return mix(s0[slot], s1[slot], fy);
}

bool insideVoxelBox(ivec3 cell) {
    return all(greaterThanEqual(cell, ivec3(0))) && all(lessThan(cell, VOX_DIMS));
}

// R = opaque (1) or partial light blocker (0.25), G = sky directly overhead, B = light exposure, A = dust exposure.
vec4 fetchVoxel(ivec3 cell) {
    return texelFetch(VoxelOccSampler,
            ivec2((cell.y & 7) * VOX_DIMS.x + cell.x, (cell.y >> 3) * VOX_DIMS.z + cell.z), 0);
}

// Returns vec3(solidOccluder, openSkyOverhead, inBounds).
vec3 sampleVoxelOcc(vec3 relPos) {
    ivec3 cell = ivec3(floor(relPos - VoxelOrigin.xyz));
    if (VoxelOrigin.w < 0.5 || !insideVoxelBox(cell)) {
        return vec3(0.0, 1.0, 0.0);
    }
    return vec3(fetchVoxel(cell).rg, 1.0);
}

// Smooth vec3(lightExposure, dustExposure, inBounds). Wall blocks are left out of the average, so
// outdoor values never bleed through a wall into the room behind it.
vec3 sampleExposure(vec3 relPos) {
    vec3 g = relPos - VoxelOrigin.xyz - 0.5;
    ivec3 base = ivec3(floor(g));
    if (VoxelOrigin.w < 0.5 || !insideVoxelBox(base) || !insideVoxelBox(base + 1)) {
        return vec3(1.0, 1.0, 0.0);
    }
    vec3 f = g - vec3(base);
    vec2 sum = vec2(0.0);
    float weight = 0.0;
    for (int k = 0; k < 8; k++) {
        ivec3 o = ivec3(k & 1, (k >> 1) & 1, k >> 2);
        vec4 v = fetchVoxel(base + o);
        if (v.r > 0.1) {
            continue;
        }
        vec3 w3 = mix(1.0 - f, f, vec3(o));
        float w = w3.x * w3.y * w3.z;
        sum += v.ba * w;
        weight += w;
    }
    return vec3(weight > 0.02 ? sum / weight : vec2(0.0), 1.0);
}

// Fraction of outdoor light left at an exposure (mirrors ExposureField.lightFraction).
float lightFraction(float exposure) {
    return pow(clamp(exposure, 0.0, 1.0), 1.7);
}

// Adds light to an already-lit pixel, keeping its texture and hue. `amount` is relative illumination.
vec3 relight(vec3 col, vec3 lightCol, float amount) {
    return col + lightCol * col * (amount / (dot(col, LUMA) + 0.12));
}

// Compute a jitter-free air-side ray origin just off the reconstructed surface pixel.
vec3 computeVoxelRayStart(vec3 hitRel, vec3 rd, vec3 surfN, bool hasValidNormal, float sceneDist) {
    float pull = min(0.14, sceneDist * 0.35);
    vec3 start = hitRel + (hasValidNormal ? (surfN * 0.14) : (-rd * pull));
    vec3 v = sampleVoxelOcc(start);
    if (v.z > 0.5 && v.x > 0.5) {
        start = hitRel - rd * min(0.24, sceneDist * 0.45);
        v = sampleVoxelOcc(start);
        if (v.z > 0.5 && v.x > 0.5 && hasValidNormal) {
            start = hitRel + surfN * 0.24;
        }
    }
    return start;
}

// Exact deterministic 3D Amanatides & Woo voxel DDA through VoxelOccSampler.
// Returns vec3(unblocked [0..1], exitDist, lastOpenSkyOverhead [0..1]).
vec3 traceVoxelDda(vec3 startRel, vec3 dir, float maxDist, int maxSteps) {
    if (VoxelOrigin.w < 0.5) {
        return vec3(1.0, 0.0, 1.0);
    }
    vec3 p = startRel - VoxelOrigin.xyz;
    ivec3 cell = ivec3(floor(p));
    if (!insideVoxelBox(cell)) {
        return vec3(1.0, 0.0, 1.0);
    }

    vec2 rg0 = fetchVoxel(cell).rg;
    if (rg0.r > 0.5) {
        return vec3(0.0, 0.0, 0.0);
    }
    float lastSky = rg0.g;

    ivec3 stepDir = ivec3(
            dir.x >= 0.0 ? 1 : -1,
            dir.y >= 0.0 ? 1 : -1,
            dir.z >= 0.0 ? 1 : -1);
    vec3 invDir = vec3(
            abs(dir.x) > 1e-6 ? (1.0 / abs(dir.x)) : 1e6,
            abs(dir.y) > 1e-6 ? (1.0 / abs(dir.y)) : 1e6,
            abs(dir.z) > 1e-6 ? (1.0 / abs(dir.z)) : 1e6);
    vec3 nextBound = vec3(
            dir.x >= 0.0 ? (float(cell.x + 1) - p.x) : (p.x - float(cell.x)),
            dir.y >= 0.0 ? (float(cell.y + 1) - p.y) : (p.y - float(cell.y)),
            dir.z >= 0.0 ? (float(cell.z + 1) - p.z) : (p.z - float(cell.z)));
    vec3 tMax = nextBound * invDir;
    float tCur = 0.0;

    for (int s = 0; s < 96; s++) {
        if (s >= maxSteps) {
            break;
        }
        if (tMax.x <= tMax.y && tMax.x <= tMax.z) {
            tCur = tMax.x;
            tMax.x += invDir.x;
            cell.x += stepDir.x;
        } else if (tMax.y <= tMax.z) {
            tCur = tMax.y;
            tMax.y += invDir.y;
            cell.y += stepDir.y;
        } else {
            tCur = tMax.z;
            tMax.z += invDir.z;
            cell.z += stepDir.z;
        }
        if (tCur >= maxDist) {
            return vec3(1.0, maxDist, lastSky);
        }
        if (!insideVoxelBox(cell)) {
            return vec3(1.0, tCur, lastSky);
        }
        vec2 rg = fetchVoxel(cell).rg;
        if (rg.r > 0.5) {
            return vec3(0.0, tCur, 0.0);
        }
        lastSky = rg.g;
    }
    return vec3(1.0, tCur, lastSky);
}

// --- Baked tileable 3D Pyroclastic Billow + Divergence-Free Curl Noise (CloudNoiseVolume) ---
// 64^3 voxels packed as an 8x8 grid of 66x66 slice tiles (1-texel wrapped gutter) in a 528x528 atlas.
// R = smooth rounded pyroclastic billows [0,1]; GBA = divergence-free 3D curl vector (128 = 0.0).
const float N_SIZE = 64.0;
const float N_TILE = 66.0;
const float N_GRID = 8.0;
const float N_ATLAS = 528.0;
const float PI = 3.14159265;

vec4 noiseSlice(float z, vec2 xy) {
    vec2 cell = vec2(mod(z, N_GRID), floor(z / N_GRID));
    return textureLod(NoiseSampler, (cell * N_TILE + xy + 1.5) / N_ATLAS, 0.0);
}

// p in tile units (1.0 = one seamless period).
vec4 noiseVol(vec3 p) {
    vec3 q = fract(p) * N_SIZE;
    float z0 = floor(q.z);
    float z1 = mod(z0 + 1.0, N_SIZE);
    return mix(noiseSlice(z0, q.xy), noiseSlice(z1, q.xy), q.z - z0);
}

// Unpack divergence-free curl vector from GBA (byte 128 -> exact 0.0 -> zero drift).
vec3 unpackCurl(vec4 n) {
    return n.gba * 2.0 - 1.00392157;
}

// Sample 2-octave divergence-free curl vector + smooth billow at an isotropic 3D tile coordinate.
// Returns vec4(billow [0..1], curl.xyz in roughly [-1..1]).
vec4 samplePyroCurl(vec3 c, bool cheap) {
    vec4 n1 = noiseVol(c);
    vec3 curl = unpackCurl(n1);
    if (cheap) {
        return vec4(n1.r, curl);
    }
    vec4 n2 = noiseVol(c * 2.15 + curl * 0.18 + vec3(3.1, 1.7, 5.3));
    vec3 curl2 = unpackCurl(n2);
    vec3 totalCurl = curl * 0.72 + curl2 * 0.28;
    // Domain-warp the billow lookup with the curl so lobes curl into coherent fluid wisps.
    float billow = mix(noiseVol(c + totalCurl * 0.22).r, n2.r, 0.28);
    return vec4(billow, totalCurl);
}

// Cohesive pyroclastic density: smooth optical falloff on a curl-warped SDF + rounded convex billows.
// Unlike coverage-division erosion, this can NEVER shatter edges into disconnected noise confetti.
float pyroDensity(float dWarped, float softEdge, float billowAmp, float billow) {
    float dFinal = dWarped - (billow - 0.40) * billowAmp;
    float body = smoothstep(softEdge, -softEdge * 0.85, dFinal);
    return body * (0.72 + 0.38 * billow);
}

// Rigid CCW rotation of a 2D vector.
vec2 rot2(vec2 q, float a) {
    float c = cos(a);
    float s = sin(a);
    return vec2(c * q.x - s * q.y, s * q.x + c * q.y);
}

const float COOL_TEMP_K = 950.0; // matches FireballCloudModel.COOL_TEMPERATURE_K

// Physically-based blackbody colour (normalised, Tanner Helland fit), 800 K .. 12000 K.
vec3 blackbody(float T) {
    float t = clamp(T, 800.0, 12000.0) / 100.0;
    vec3 c;
    c.r = t <= 66.0 ? 1.0 : clamp(1.292936 * pow(t - 60.0, -0.1332047592), 0.0, 1.0);
    c.g = t <= 66.0 ? clamp(0.3900815788 * log(t) - 0.6318414438, 0.0, 1.0)
                    : clamp(1.129890861 * pow(t - 60.0, -0.0755148492), 0.0, 1.0);
    c.b = t >= 66.0 ? 1.0 : (t <= 19.0 ? 0.0 : clamp(0.5432067891 * log(t - 10.0) - 1.19625408914, 0.0, 1.0));
    return c;
}

// Photographically-calibrated incandescent radiance relative to sunlit terrain (~0.5 sRGB):
//   1100 K (glowing ember cap core) -> ~0.35 deep fiery red-orange
//   1650 K (cooler flame curls)     -> ~1.00 vivid bright orange
//   2250 K (hydrocarbon/HE flame)   -> ~2.80 blazing yellow-orange
//   3300 K (HE prompt flash)        -> ~8.50 blinding warm white-gold
//   6500 K (nuclear plasma sphere)  -> ~65.0 searing sun-white
vec3 incandescence(float T) {
    float x = max(T - 800.0, 0.0) / 850.0;
    return blackbody(T) * pow(x, 2.2);
}

// Filmic emission tone map: keeps fiery orange deeply saturated at moderate radiance, smoothly
// bleaching only genuinely overexposed cores (L > 1.6) toward incandescent yellow-white.
vec3 toneMapEmission(vec3 e) {
    float L = dot(e, LUMA);
    if (L < 1e-5) {
        return vec3(0.0);
    }
    float Lt = 1.0 - exp(-L * 1.15);
    vec3 c = e * (Lt / L);
    float bleach = smoothstep(1.6, 8.0, L);
    c = mix(c, vec3(Lt), bleach * 0.85);
    // Scale, never clip: clipping red while green keeps climbing turns orange fire lemon yellow
    return c / max(1.0, max(c.r, max(c.g, c.b)));
}

// Henyey-Greenstein phase * 4pi (isotropic = 1)
float hg4pi(float cosT, float g) {
    float g2 = g * g;
    return (1.0 - g2) / pow(max(1e-4, 1.0 + g2 - 2.0 * g * cosT), 1.5);
}

// --- Volumetric density evaluators ---

// Radius of the ring the cap rolls around. A nuclear cap opens out into a wide doughnut as it matures.
float capRingRadius(float majorR, float flatten, bool nuclear) {
    return majorR * (nuclear ? 1.20 + 0.65 * flatten : 1.0 + 0.35 * flatten);
}

// Analytic base SDF of the mushroom cap + hourglass/trumpet-pedestal stem (cheap ALU only,
// safe to re-evaluate on curl-warped p). Follows buoyant-plume morphology: wide concave ground
// suction bell -> slender accelerated waist (vena contracta) -> flared upper throat into the cap.
float mushroomCoreSdf(
        vec3 p, float capY, float capMajor, float minorR, float vSquash,
        bool surfaceContact, bool nuclear, float localGroundY, float stemTop, float majorR, float phase) {
    float rHoriz = length(p.xz);
    vec2 qCap = vec2(rHoriz - capMajor, (p.y - capY) / vSquash);
    float torusD = length(vec2(qCap.x, qCap.y * 1.1)) - minorR;
    float crownA = capMajor + 0.15 * minorR;
    float crownB = minorR * (nuclear ? 1.05 : 1.2) * vSquash;
    vec3 crownQ = vec3(p.x / crownA, (p.y - (capY + 0.1 * minorR)) / crownB, p.z / crownA);
    float crownD = (length(crownQ) - 1.0) * min(crownA, crownB);
    float d = smin(torusD, crownD, minorR * 0.42);
    if (nuclear) {
        // Hollow underside: the rim curls down and tucks in under itself around the stem
        vec2 dent = vec2(rHoriz / (capMajor * 0.78), (p.y - (capY - minorR * 1.10 * vSquash)) / (minorR * 0.95 * vSquash));
        float dentD = (length(dent) - 1.0) * minorR * 0.80;
        d = -smin(-d, dentD, minorR * 0.35);
    }

    if (surfaceContact) {
        float stemBottom = min(0.0, localGroundY) - 2.0;
        float stemFrac = clamp((p.y - stemBottom) / max(capY - stemBottom, 1.0), 0.0, 1.0);
        // Slender suction throat in mid-column, wide concave pedestal at ground, flared trumpet neck at cap
        float rThroat = max(0.95, majorR * (nuclear ? 0.21 : 0.17));
        float footFlare = pow(1.0 - stemFrac, 2.6) * (majorR * (nuclear ? 0.48 : 0.34));
        float neckFlare = pow(smoothstep(0.68, 1.0, stemFrac), 2.0) * (majorR * (nuclear ? 0.22 : 0.16));
        float stemR = rThroat + footFlare + neckFlare;
        // Subtle organic column sway (anchored at ground zero and cap center) to break cylinder symmetry
        vec2 sway = vec2(sin(stemFrac * 4.2 + phase), cos(stemFrac * 3.5 + phase * 1.7))
                * (rThroat * 0.22 * sin(stemFrac * PI));
        float rStem = length(p.xz - sway);
        float stemD = max(rStem - stemR, max(stemBottom - p.y, p.y - stemTop));
        d = smin(d, stemD, minorR * 0.52);
    }
    return d;
}

// Mushroom cloud: singularity-free vortex-ring cap + rising dust stem + rolling terrain base surge.
// Uses volume-preserving 3D curl-noise domain warping so edges curl into coherent fluid wisps.
// Returns vec4(smokeDensity, veilDensity, sdfSkipHint (blocks), capWeight).
vec4 sampleMushroomVolume(
        vec3 p, float capY, float majorR, float minorR, float flatten, float rollAngle,
        float plumeScale, float ageSec, bool surfaceContact, bool nuclear, int blastIdx, float terrainSpan,
        float phase, bool cheap) {

    float rHoriz = length(p.xz);
    vec2 radialDir = rHoriz > 1e-3 ? (p.xz / rHoriz) : vec2(1.0, 0.0);
    vec3 seedOff = vec3(phase, phase * 1.618, phase * 0.577);

    float capMajor = capRingRadius(majorR, flatten, nuclear);
    float vSquash = 1.0 - 0.40 * flatten;

    float localGroundY = 0.0;
    float hAboveGround = p.y;
    float stemTop = capY;
    float surgeD = 1e5;
    float surgeTube = 1.0;
    float surgeRingR = 0.0;
    float surgeFade = 0.0;
    float surgeHeight = 1.0;

    if (surfaceContact) {
        localGroundY = sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
        hAboveGround = p.y - localGroundY;
        float stemBottom = min(0.0, localGroundY) - 2.0;
        float stemGrow = nuclear ? smoothstep(0.6, 7.0, ageSec) : smoothstep(0.1, 1.8, ageSec);
        stemTop = mix(stemBottom, capY, stemGrow);

        // Terrain-hugging base surge: organic multi-lobe billowing front that hugs water/ground flush,
        // surges down valleys/riverbeds/canyons (via tangent-neighbor concavity), and stalls against hills.
        float surgeScale = nuclear ? 1.0 : 0.68;
        float surgeAge = min(ageSec, nuclear ? 18.0 : 10.0);
        float baseSurgeR = (majorR * 0.85 + surgeAge * (2.1 + 0.85 * sqrt(plumeScale))) * surgeScale;
        float ang = atan(radialDir.y, radialDir.x);
        float lobeFactor = 1.0
                + 0.18 * sin(ang * 3.0 + phase * 1.1)
                + 0.12 * cos(ang * 5.0 - phase * 1.7)
                + 0.07 * sin(ang * 8.0 + phase * 2.3);

        // Detect valleys, river channels, and street canyons perpendicular to radial flow (2 cheap texture taps)
        float channelGain = 0.0;
        if (hAboveGround < minorR * 2.4) {
            float chanStep = clamp(terrainSpan * 0.14, 4.0, 12.0);
            vec2 tang = vec2(-radialDir.y, radialDir.x);
            float hL = sampleLocalTerrainY(p.xz + tang * chanStep, blastIdx, terrainSpan);
            float hR = sampleLocalTerrainY(p.xz - tang * chanStep, blastIdx, terrainSpan);
            float valleyDepth = max(0.0, 0.5 * (hL + hR) - localGroundY);
            channelGain = clamp(valleyDepth * 1.85, 0.0, 24.0) * surgeScale;
        }

        float downhillGain = clamp(-localGroundY * 1.25, 0.0, 28.0) * surgeScale;
        float uphillDrag = clamp(localGroundY * 0.62, 0.0, 16.0);
        float effectiveSurgeR = max(majorR * 0.55, baseSurgeR * lobeFactor + downhillGain + channelGain - uphillDrag);
        surgeTube = max(1.6, minorR * (nuclear ? 0.46 : 0.35));
        float extraLife = clamp(-localGroundY * 0.25 + channelGain * 0.15, 0.0, 6.0);
        float surgeHold = nuclear ? 12.0 : 4.0;
        surgeFade = clamp(1.0 - max(0.0, ageSec - (surgeHold + extraLife)) / (nuclear ? 18.0 : 9.0), 0.0, 1.0);
        if (surgeFade > 0.02) {
            surgeRingR = effectiveSurgeR * 0.72;
            // Crest height swells near the rolling outer wave front and settles downward as surgeFade drops,
            // keeping the underside permanently seated flush into the ground/water (never floating in mid-air!).
            float crestBoost = 1.0 + 0.38 * exp(-pow((rHoriz - surgeRingR) / max(2.5, surgeTube * 1.4), 2.0));
            surgeHeight = surgeTube * (0.45 + 0.65 * surgeFade) * crestBoost;
            if (nuclear && hAboveGround < surgeTube * 3.5) {
                // Heaped, uneven billows that slope down towards the front, not a level bank
                float heap = noiseVol(vec3(p.xz - radialDir * ageSec * 1.6, 0.0).xzy / (surgeTube * 7.0) + seedOff).r;
                surgeHeight *= (0.30 + 1.25 * heap) * (1.0 - 0.55 * smoothstep(0.35, 1.0, rHoriz / max(surgeRingR, 1.0)));
            }
            float rExcess = max(0.0, rHoriz - surgeRingR);
            float vAbove = max(0.0, hAboveGround - surgeHeight * 0.22);
            float vBelow = max(0.0, -hAboveGround - 4.2);
            surgeD = length(vec2(rExcess, max(vAbove, vBelow * 1.6) * 1.28)) - surgeHeight;
        }
    }

    float dBase = mushroomCoreSdf(p, capY, capMajor, minorR, vSquash, surfaceContact, nuclear, localGroundY, stemTop, majorR, phase);

    // Condensation veil: moist air pushed up and over by the rising cap briefly turns to thin cloud.
    // It drapes over the crown and hangs in a loose skirt below the rim.
    float veilEnv = 0.0;
    float veilD = 1e5;
    float veilThick = 1.0;
    vec3 veilQ = vec3(0.0);
    if (nuclear && ageSec > 5.0 && ageSec < 26.0) {
        veilEnv = smoothstep(5.0, 10.0, ageSec) * (1.0 - smoothstep(15.0, 26.0, ageSec));
        vec3 veilR = vec3(capMajor + minorR * 1.75, minorR * 2.35 * vSquash, capMajor + minorR * 1.75);
        veilQ = vec3(p.x, p.y - (capY - minorR * 0.25), p.z) / veilR;
        veilThick = minorR * 0.34;
        veilD = abs((length(veilQ) - 1.0) * veilR.y) - veilThick * 2.0;
    }

    // Conservative empty-space skip envelope (bounds max stem/cap curl warp + billow + soft edge + collar)
    float maxWarp = minorR * (nuclear ? 0.64 : 0.48);
    float billowAmp = minorR * 0.30;
    float baseSoftEdge = max(0.55, minorR * (nuclear ? 0.22 : 0.28));
    float maxShift = maxWarp * 1.35 + billowAmp * 0.65 + baseSoftEdge * 1.35 + (nuclear ? minorR * 0.38 : 0.0);
    float surgeShift = surgeTube * 1.05 + max(0.45, surgeTube * 0.50);
    float hint = min(min(dBase - maxShift, surgeD - surgeShift), veilEnv > 0.005 ? veilD : 1e5);
    if (hint > 0.0) {
        return vec4(0.0, 0.0, hint, 0.0);
    }

    // Region blend weights (smooth, never hard branches)
    float wCap = smoothstep(capY - minorR * 2.0 * vSquash, capY - minorR * 0.85 * vSquash, p.y);
    float wSurge = 0.0;
    if (surgeD < 1e4) {
        wSurge = (1.0 - smoothstep(surgeTube * 1.5, surgeTube * 2.5, hAboveGround))
                * smoothstep(majorR * 0.30, majorR * 0.65, rHoriz);
    }

    float capTile = max(7.5, minorR * 2.6);
    float stemTile = max(5.0, minorR * 1.9);

    vec4 pyro = vec4(0.0);

    // 1. Cap: singularity-free Hill's vortex-ring velocity field in isotropic 3D space!
    //    Straight UP through the center axis (no r=0 seam!), fountaining outward at the crown,
    //    rolling down the rim, and tucking inward underneath. Bounded dual-phase flow (sin^2 blend,
    //    <= 0.38 tile displacement) ensures ZERO stretching at any age.
    if (wCap > 0.01) {
        float dy = (p.y - capY) / max(vSquash, 0.3);
        vec2 vXZ = p.xz * (dy / max(minorR * 1.15, capMajor * 0.85)) * exp(-rHoriz / max(1.5, capMajor * 1.45));
        float vY = ((capMajor - rHoriz) / max(minorR * 1.05, capMajor * 0.72)) * exp(-abs(dy) / max(1.5, minorR * 1.55));
        vec3 vFlow = vec3(vXZ.x, vY, vXZ.y);
        float vLen = length(vFlow);
        if (vLen > 1.0) {
            vFlow /= vLen;
        }
        float flowCycle = rollAngle * 0.42;
        float ph0 = fract(flowCycle);
        float ph1 = fract(flowCycle + 0.5);
        float s0 = sin(PI * ph0);
        float w0 = s0 * s0; // w0 + w1 == 1.0 identically, smooth zero-slope at phase resets
        float advAmp = 0.38;
        vec3 baseC = vec3(p.x, p.y - capY, p.z) / capTile + seedOff;
        vec4 p0 = samplePyroCurl(baseC - vFlow * (ph0 * advAmp), cheap);
        vec4 p1 = samplePyroCurl(baseC - vFlow * (ph1 * advAmp) + vec3(0.41, 0.27, 0.63), cheap);
        pyro += wCap * mix(p1, p0, w0);
    }

    // 2. Stem: deliberate buoyant updraft driven by monotonic rollAngle (slows naturally as the
    //    cloud stabilises) + static conformal funnel pinch at the wide ground pedestal so dust
    //    billows visibly converge inward off the terrain and rise smoothly up into the cap!
    if (wCap < 0.99) {
        float stemFrac = clamp(hAboveGround / max(capY - localGroundY, 1.0), 0.0, 1.0);
        float updraftTiles = rollAngle * (nuclear ? 0.54 : 0.44);
        float funnelScale = 1.0 / (1.0 + 0.65 * pow(1.0 - stemFrac, 2.2));
        vec2 xz = rot2(p.xz * funnelScale, ageSec * 0.045);
        // Stretched along the updraft, so the stem reads as rising streamers rather than stacked rings
        vec3 cStem = vec3(xz.x, p.y * (nuclear ? 0.42 : 1.0), xz.y) / stemTile - vec3(0.0, updraftTiles, 0.0) + seedOff * 1.3;
        pyro += (1.0 - wCap) * samplePyroCurl(cStem, cheap);
    }

    // 3. Base surge: isotropic outward roll hugging the sloped terrain (bounded dual-phase flow)
    if (wSurge > 0.01) {
        float surgeTile = max(5.0, surgeTube * 2.6);
        float sc = ageSec * 0.45 / max(1.0, sqrt(surgeTube * 0.5));
        float sp0 = fract(sc);
        float sp1 = fract(sc + 0.5);
        float ss0 = sin(PI * sp0);
        float sw0 = ss0 * ss0;
        vec3 sVel = vec3(radialDir.x, -0.25, radialDir.y) * 0.38;
        vec3 sBase = vec3(p.x, hAboveGround, p.z) / surgeTile + seedOff * 0.7 + vec3(9.1, 2.3, 4.7);
        vec4 spA = samplePyroCurl(sBase - sVel * sp0, cheap);
        vec4 spB = samplePyroCurl(sBase - sVel * sp1 + vec3(0.53, 0.19, 0.37), cheap);
        pyro = mix(pyro, mix(spB, spA, sw0), wSurge);
    }

    float billow = pyro.x;
    vec3 curl = pyro.yzw;

    // Domain-warp p by the divergence-free 3D curl vector and re-evaluate the analytic SDF!
    // Slightly stronger curl & softer wisps on the stem break up any geometric cylinder feel.
    float warpAmp = mix(minorR * (nuclear ? 0.62 : 0.46), minorR * (nuclear ? 0.42 : 0.34), wCap);
    float softEdge = baseSoftEdge * mix(nuclear ? 2.1 : 1.28, 1.0, wCap);
    vec3 pWarped = p + curl * warpAmp;
    float dWarped = mushroomCoreSdf(pWarped, capY, capMajor, minorR, vSquash, surfaceContact, nuclear, localGroundY, stemTop, majorR, phase);
    if (nuclear && wCap > 0.01) {
        // Large cauliflower lobes that swell as the cap rolls
        float lobes = noiseVol(vec3(p.x, (p.y - capY) * 1.2, p.z) / (minorR * 4.6) + seedOff * 0.8 + vec3(0.0, -rollAngle * 0.05, 0.0)).r;
        dWarped -= (lobes - 0.48) * minorR * 0.80 * wCap;
    }
    float dens = pyroDensity(dWarped, softEdge, billowAmp, billow);
    // Conventional HE plumes are airier in the stem/tail than a dense nuclear pyrocumulus
    if (!nuclear) {
        dens *= mix(0.62, 0.85, wCap);
    } else {
        // The stem is torn dust, not a solid pillar
        dens *= mix(0.35 + 0.85 * smoothstep(0.25, 0.75, billow), 1.0, wCap);
    }

    if (surgeD < 1e4) {
        vec3 pSW = p + curl * (surgeTube * 0.38);
        float rSW = length(pSW.xz);
        // Keep vertical curl displacement from lifting the surge floor off flat water/ground
        float hSW = p.y + max(curl.y * (surgeTube * 0.30), -0.35 * max(0.0, hAboveGround)) - localGroundY;
        float rExcess = max(0.0, rSW - surgeRingR);
        float vAbove = max(0.0, hSW - surgeHeight * 0.22);
        float vBelow = max(0.0, -hSW - 1.6);
        float sWarped = length(vec2(rExcess, max(vAbove, vBelow * 1.6) * 1.28)) - surgeHeight;
        float surgeDens = pyroDensity(sWarped, max(0.55, surgeHeight * 0.60), surgeHeight * 0.62, billow);
        // Thins towards its leading edge instead of ending in a wall
        surgeDens *= 1.0 - 0.80 * smoothstep(0.55, 1.10, rSW / max(surgeRingR + surgeHeight, 1.0));
        surgeDens *= smoothstep(0.02, 0.55, surgeFade);
        dens = max(dens, surgeDens);
    }

    // The nuclear cap condenses out of the cooling plasma fireball; keep the young plasma unobstructed.
    if (nuclear) {
        dens *= mix(0.06, 1.0, smoothstep(1.2, 7.5, ageSec));
    }

    float veilDensity = 0.0;
    if (!cheap && veilEnv > 0.005 && veilD < 0.0) {
        float off = (veilD + veilThick * 2.0) / veilThick;
        float ny = veilQ.y / max(length(veilQ), 1e-3);
        float where = smoothstep(0.30, 0.85, ny) + 0.65 * smoothstep(-0.62, -0.38, ny) * (1.0 - smoothstep(-0.20, 0.02, ny));
        float patches = noiseVol(vec3(p.x, (p.y - capY) * 2.2, p.z) / (minorR * 5.0) + seedOff + vec3(0.0, ageSec * 0.012, 0.0)).r;
        veilDensity = exp(-off * off) * where * smoothstep(0.30, 0.75, patches) * veilEnv * 0.16;
    }

    return vec4(dens, veilDensity, hint, wCap);
}

// Clouds lean and drift the way Minecraft's own clouds travel.
const vec3 WIND = vec3(-0.95, 0.0, 0.12);

vec3 smokeDrift(float ageSec) {
    return WIND * min(ageSec, 30.0) * 1.5;
}

// Lopsided stack of smoke lobes for conventional blasts (never a neat ball on a stem). Worked out once per
// blast: doing it for every sample made these the slowest thing on screen.
vec4 burstLobes[5]; // centre, radius
float burstCloudGap = 0.0; // from the last sample to the smoke cloud, at least

void placeBurstLobes(float r, float h, bool surfaceContact, float phase, vec3 drift) {
    for (int k = 0; k < 5; k++) {
        float f = (float(k) + 0.4) / 5.0;
        float hf = surfaceContact ? f : 0.5 + (f - 0.5) * 0.4;
        float az = phase * 6.283 + float(k) * 2.4;
        float off = r * (0.30 + 0.62 * fract(phase * 7.3 + float(k) * 0.37)) * (surfaceContact ? 0.45 + 0.75 * f : 1.0);
        float rad = r * mix(0.40, 0.72, smoothstep(0.0, 0.75, f)) * (0.62 + 0.76 * fract(phase * 3.1 + float(k) * 0.618));
        burstLobes[k] = vec4(vec3(cos(az) * off, h * hf, sin(az) * off) + drift * f, rad);
    }
}

float burstCloudSdf(vec3 p, float r) {
    const vec3 SQUASH = vec3(1.0, 0.88, 1.0);
    float k = r * 0.28;
    float d = length((p - burstLobes[0].xyz) * SQUASH) - burstLobes[0].w;
    d = smin(d, length((p - burstLobes[1].xyz) * SQUASH) - burstLobes[1].w, k);
    d = smin(d, length((p - burstLobes[2].xyz) * SQUASH) - burstLobes[2].w, k);
    d = smin(d, length((p - burstLobes[3].xyz) * SQUASH) - burstLobes[3].w, k);
    return smin(d, length((p - burstLobes[4].xyz) * SQUASH) - burstLobes[4].w, k);
}

// Conventional blast: earth thrown on ballistic arcs, a ragged ground dust ring, and a leaning smoke cloud.
// `burstR` is the fully expanded fireball radius. Returns vec3(density, sdfSkipHint, earthShare).
vec3 sampleGroundBurst(
        vec3 p, float capY, float majorR, float burstR, float ageSec,
        bool surfaceContact, int blastIdx, float terrainSpan, float phase, bool cheap) {

    float r = max(1.4, majorR * 1.10);
    float h = max(2.0, capY * 1.12);
    vec3 seed = vec3(phase, phase * 1.618, phase * 0.577);
    vec3 drift = smokeDrift(ageSec);

    float warpAmp = r * 0.62;
    float billowAmp = r * 0.58;
    float softEdge = max(0.40, r * 0.24);
    float dCloud = burstCloudSdf(p, r);
    float hint = dCloud - (warpAmp * 1.2 + billowAmp * 0.6 + softEdge);
    burstCloudGap = cheap ? burstCloudGap : hint;
    float cloud = 0.0;
    if (hint <= 0.0) {
        vec3 c = (p - drift * 0.5 - vec3(0.0, ageSec * 1.6, 0.0)) / max(4.0, r * 1.45) + seed;
        vec4 pyro = samplePyroCurl(c, cheap);
        float dWarped = burstCloudSdf(p + pyro.yzw * warpAmp, r);
        cloud = pyroDensity(dWarped, softEdge, billowAmp, pyro.x);
        // The foot of the column thins first, leaving drifting smoke behind
        float foot = smoothstep(-0.05, 0.75, p.y / h);
        cloud *= mix(1.0, 0.08 + 0.92 * foot, smoothstep(2.0, 7.0, ageSec)) * exp(-max(0.0, ageSec - 3.5) / 3.8)
                * smoothstep(0.05, 0.6, ageSec);
    }

    float earth = 0.0;
    if (surfaceContact && !cheap) { // thrown earth and dust are too thin to be worth casting shadows from
        float vMax = sqrt(96.0 * burstR) * 1.25;
        float above = p.y - sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
        if (ageSec < 3.4) {
            // Turbulence grows with time, so no thrown shape survives long enough to be seen falling whole
            vec3 q = p + unpackCurl(noiseVol(p / (burstR * 2.6) + seed + vec3(0.0, ageSec * 0.13, ageSec * 0.07)))
                    * burstR * 0.75 * smoothstep(0.25, 2.2, ageSec);

            // Heavy clods: work back to the launch velocity that brings one here by now, under drag and gravity
            float travel = 1.1 * (1.0 - exp(-ageSec / 1.1));
            vec3 launch = (q + vec3(0.0, 4.5 * ageSec * ageSec, 0.0)) / max(travel, 0.02);
            float speed = length(launch) / vMax;
            float heavyLife = 1.0 - smoothstep(0.55, 1.45, ageSec); // spent before the fall becomes obvious
            if (heavyLife > 0.0) {
                hint = min(hint, (speed - 1.45) * vMax * travel - burstR * 0.8);
            }
            if (heavyLife > 0.0 && speed < 1.45 && launch.y > speed * vMax * 0.12) {
                vec3 dir = launch / max(speed * vMax, 1e-3);
                float spikes = mix(noiseVol(dir * 0.85 + seed).r, noiseVol(dir * 2.4 + seed * 1.7).r, 0.45);
                float reach = (0.16 + 1.9 * spikes * spikes) * smoothstep(0.10, 0.50, dir.y);
                // Jets crumble into separate clods as they stretch, and are gone into dust by the time they land
                float clods = noiseVol(launch / (vMax * mix(0.42, 0.24, smoothstep(0.2, 1.0, ageSec))) + seed).r;
                float crumble = mix(-0.35, 0.75, smoothstep(0.20, 1.25, ageSec));
                float landing = mix(1.0, smoothstep(0.0, burstR * 0.8, above), smoothstep(0.5, 1.1, ageSec));
                earth = smoothstep(reach, reach * 0.45, speed) * smoothstep(crumble, crumble + 0.38, clods)
                        * smoothstep(0.03, 0.22, ageSec) * heavyLife * landing * 1.6;
            }

            // Fine dust: thrown along the same jets, stops short in the air, then hangs, spreads and thins.
            // It takes over the shape of each jet as the clods crumble out of it.
            float fineTravel = 0.62 * (1.0 - exp(-ageSec / 0.45)) * (1.0 + 0.07 * ageSec);
            vec3 fine = (q - drift * 0.8 + vec3(0.0, 0.8 * max(0.0, ageSec - 0.6), 0.0)) / max(fineTravel, 0.02);
            float fineSpeed = length(fine) / vMax;
            hint = min(hint, (fineSpeed - 1.5) * vMax * fineTravel - burstR * 0.8);
            if (fineSpeed < 1.5 && fine.y > fineSpeed * vMax * 0.07) {
                vec3 dir = fine / max(fineSpeed * vMax, 1e-3);
                float jets = noiseVol(dir * 0.85 + seed).r;
                float reach = (0.30 + 1.7 * jets * jets) * smoothstep(0.05, 0.50, dir.y);
                float puffs = noiseVol(q / (burstR * 1.5) + seed * 1.3 + vec3(0.0, -ageSec * 0.12, 0.0)).r;
                float thin = smoothstep(0.6, 3.4, ageSec); // holes open up until only wisps are left
                earth += smoothstep(reach, reach * mix(0.35, 0.0, thin), fineSpeed)
                        * smoothstep(thin * 0.75 - 0.25, thin * 0.75 + 0.35, puffs)
                        * smoothstep(0.12, 0.8, ageSec) * (1.0 - thin) * 0.60;
            }
        }
        float hAbove = above;
        float rHoriz = length(p.xz - drift.xz * 0.15);
        float ringMax = burstR * (1.1 + 2.7 * (1.0 - exp(-ageSec / 1.2)));
        float ringH = burstR * (0.16 + 0.07 * min(ageSec, 5.0));
        hint = min(hint, max(rHoriz - ringMax * 1.3, hAbove - ringH * 3.2));
        if (rHoriz < ringMax * 1.3 && hAbove < ringH * 3.2 && ageSec < 14.0) {
            vec2 az = p.xz / max(rHoriz, 0.1);
            float ragged = noiseVol(vec3(az * 0.7, 0.0) + seed).r;
            float n = noiseVol(vec3(p.xz - az * ageSec * 1.5, p.y).xzy / max(5.0, burstR * 1.8) + seed).r;
            float ring = smoothstep(ringMax * (0.65 + 0.65 * ragged), ringMax * 0.30, rHoriz)
                    * exp(-max(hAbove, 0.0) / ringH);
            earth += ring * (0.12 + 1.1 * n * n) * exp(-max(0.0, ageSec - 1.5) / 3.5) * 0.75 * smoothstep(0.05, 0.5, ageSec);
        }
    }
    float total = cloud + earth;
    return vec3(total, hint, earth / max(total, 1e-4));
}

float sampleNapalmVolume(
        vec3 p, float capY, float majorR, float ageSec,
        int blastIdx, float terrainSpan, float phase, bool cheap) {

    float localGroundY = sampleLocalTerrainY(p.xz, blastIdx, terrainSpan);
    float hAbove = p.y - localGroundY;

    float spread = max(4.5, majorR * 1.85) + clamp(-localGroundY * 0.5, 0.0, 8.0);
    float height = max(6.0, min(28.0, capY * 0.85 + ageSec * 1.1));
    float yFrac = clamp(hAbove / height, 0.0, 1.0);
    float radAtY = spread * (1.0 - 0.25 * yFrac);
    float dBase = max(length(p.xz) - radAtY, max(-hAbove - 0.8, hAbove - height));

    float warpAmp = spread * 0.22;
    float billowAmp = spread * 0.20;
    float softEdge = max(0.65, spread * 0.16);
    if (dBase > warpAmp * 1.35 + billowAmp * 0.65 + softEdge) {
        return 0.0;
    }
    vec3 c = (p - vec3(0.0, ageSec * 2.4, 0.0)) / max(5.0, spread * 1.1) + vec3(phase, phase * 1.618, phase * 0.577);
    vec4 pyro = samplePyroCurl(c, cheap);
    vec3 pw = p + pyro.yzw * warpAmp;
    float hW = pw.y - localGroundY;
    float dWarped = max(length(pw.xz) - radAtY, max(-hW - 0.8, hW - height));
    return pyroDensity(dWarped, softEdge, billowAmp, pyro.x) * smoothstep(1.0, 0.72, yFrac);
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
    float vert = smoothstep(-5.0, 0.35, hAbove) * smoothstep(thickness, thickness * 0.15, hAbove);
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

float sampleThermiteBurstVolume(vec3 p, float majorR, float ageSec, float phase, bool cheap) {
    float r = max(4.0, majorR * 1.4 + min(ageSec, 6.0) * 1.1);
    float dBase = length(p) - r;
    float warpAmp = r * 0.30;
    float billowAmp = r * 0.26;
    float softEdge = max(0.55, r * 0.22);
    if (dBase > warpAmp * 1.35 + billowAmp * 0.65 + softEdge) {
        return 0.0;
    }
    vec3 c = (p - vec3(0.0, ageSec * 0.55, 0.0)) / max(4.5, r * 1.7) + vec3(phase, phase * 1.618, phase * 0.577);
    vec4 pyro = samplePyroCurl(c, cheap);
    float dWarped = length(p + pyro.yzw * warpAmp) - r;
    return pyroDensity(dWarped, softEdge, billowAmp, pyro.x);
}

// Incandescent fireball: material-space expansion + divergence-free 3D curl-noise domain warp.
// Early nuclear plasma is a razor-crisp blinding sphere; as buoyancy takes over, the curl field
// folds the surface into cohesive boiling flame plumes & curling wisps (never shredded edge noise).
// `life` = luminosity plateau (1 -> 0). Returns vec3(density, heatFactor, sootFold).
vec3 sampleFireball(vec3 p, vec3 fc, float R, float turb, float life, float ageSec, float phase, bool nuclear, bool cheap) {
    vec3 rel = p - fc;
    float r = length(rel);
    if (R < 0.4 || r > R * 1.75) {
        return vec3(0.0);
    }
    // Material coordinates normalized by R: convective cells expand radially WITH the fireball!
    vec3 u = rel / R;
    float boilT = ageSec * (nuclear ? 0.55 : 1.05);
    vec3 c1 = u * 0.46 + vec3(phase * 0.17, phase * 0.31 - boilT * 0.22, phase * 0.13);
    vec4 n1 = noiseVol(c1);
    vec3 curl = unpackCurl(n1);
    float billow = n1.r;
    if (!cheap) {
        vec3 c2 = u * 1.02 + curl * 0.24 + vec3(phase * 0.29 + 2.3, phase * 0.11 - boilT * 0.46, phase * 0.41 + 1.7);
        vec4 n2 = noiseVol(c2);
        vec3 curl2 = unpackCurl(n2);
        curl = curl * 0.70 + curl2 * 0.30;
        billow = n1.r * 0.58 + n2.r * 0.42;
    }

    // Volume-preserving curl warp folds the fireball surface into buoyant boiling flame plumes & wisps
    vec3 uW = u + curl * ((nuclear ? 0.34 : 0.62) * turb);
    uW.y *= mix(1.0, 0.85, turb * (1.0 - 0.5 * life));
    float rW = length(uW);

    // Cohesive shrinking into the hottest buoyant tongues during burnout (no detached noise confetti)
    float burnR = mix(0.58, 1.04, pow(max(life, 0.0), 0.42));
    float dn = rW - burnR - (billow - 0.42) * ((nuclear ? 0.24 : 0.55) * turb);
    float edge = 0.035 + 0.14 * turb;
    float dens = smoothstep(edge, -edge * 0.9, dn);
    if (dens <= 0.002) {
        return vec3(0.0);
    }

    float rr = clamp(rW / max(burnR, 0.2), 0.0, 1.0);
    // Blazing bright interior convective cells against a slightly cooler, fiery-orange curled limb
    float heat = (1.0 - 0.30 * rr * rr) * (0.86 + 0.36 * billow);
    // Curling dark soot veils form smoothly along the outer cooler troughs of the same fluid field
    float sootFold = (1.0 - smoothstep(0.16, 0.50, billow)) * smoothstep(0.32, 0.98, rr + (1.0 - life) * 0.45);
    return vec3(dens, heat, sootFold);
}

// How much light each block of a cloud stops, where it is thickest. `size` is the radius it is drawn within.
float cloudDensity(int style, bool nuclear, float size) {
    if (style == 3) {
        return 0.36;
    }
    if (style == 2) {
        return 1.25 / max(1.0, sqrt(size * 0.12));
    }
    float thin = (style == 1 && !nuclear) ? 0.58 : (style == 0 ? 0.68 : 1.0);
    return 2.3 * thin / max(1.0, pow(size * 0.08, 0.55));
}

// How many times over a blob of smoke stops the light, where each block of it stops `thickness`. A cloud has no edge,
// so its shadow must not have one: how dark it is follows how far the light passes from the middle, falling off gently
// from well inside the blob to well outside it. `soft` is how far, as a part of its size, and `ragged` bends the outline.
float smokeDepth(vec3 ro, vec3 rd, vec3 center, vec3 radii, float thickness, float soft, float ragged) {
    vec3 invR = 1.0 / max(radii, vec3(0.25));
    vec3 oc = (center - ro) * invR;
    vec3 d = rd * invR;
    float dd = dot(d, d);
    float along = dot(oc, d) / dd; // blocks to where the light passes closest to the middle
    float miss = length(oc - d * along) + ragged;
    if (miss > 1.0 + soft * 0.7) {
        return 0.0;
    }
    float through = 2.0 / sqrt(dd); // blocks of smoke right through the middle
    float ahead = smoothstep(-0.5, 0.5, along / through); // only smoke between here and the sun counts
    float stopped = 0.94 * (1.0 - exp(-through * thickness * 0.5));
    return -log(1.0 - stopped * (1.0 - smoothstep(1.0 - soft, 1.0 + soft * 0.7, miss)) * ahead);
}

// Analytic sun-directional shadow opacity [0..1] cast by a rising mushroom cloud or dust column
// onto world geometry at blast-local position `p0` (no marching, no textures). It follows how much
// smoke the sunlight has to cross: a mushroom cloud brings darkness, the last wisps of a small one next to nothing.
float analyticPlumeGroundShadow(
        vec3 p0, vec3 sunDir, int style, bool surfaceContact, bool nuclear,
        float capY, float majorR, float minorR, float capFlatten,
        float ageSec, float globalFade, float fbStr, float phase) {
    if (globalFade <= 0.01) {
        return 0.0;
    }

    float depth = 0.0; // how many times over the light is stopped
    // The higher the cloud, the further its shadow spreads out. Slow, broad bulges, which move as the cloud does,
    // keep the outline from being a neat oval.
    float size = max(majorR + minorR, 2.0);
    float up = max(0.0, capY - p0.y);
    float soft = clamp(0.62 + 0.10 * up / size, 0.62, 0.92);
    vec3 across = (p0 - sunDir * dot(p0, sunDir)) / size;
    float ragged = 0.11 * (sin(across.x * 2.3 + across.z * 1.1 + phase * 6.3 + ageSec * 0.05)
            + sin(across.z * 2.9 - across.x * 0.7 + phase * 11.0 - ageSec * 0.04));
    if (style == 1) {
        float capMajor = capRingRadius(majorR, capFlatten, nuclear);
        float vSquash = 1.0 - 0.40 * capFlatten;
        float capRX = capMajor + minorR * 1.15;
        float capRY = max(minorR * 1.18 * vSquash, 1.5);

        float thickness = cloudDensity(style, nuclear, max(capY * 0.62, capRX + minorR))
                * (nuclear ? mix(0.06, 0.6, smoothstep(1.2, 7.5, ageSec)) : 0.5);
        depth = smokeDepth(p0, sunDir, vec3(0.0, capY, 0.0), vec3(capRX, capRY, capRX), thickness, soft, ragged);
        if (surfaceContact && capY > 3.0) {
            float stemGrow = nuclear ? smoothstep(0.6, 7.0, ageSec) : smoothstep(0.1, 1.8, ageSec);
            float stemTop = capY * stemGrow;
            if (stemTop > 1.0 && p0.y < stemTop) {
                float stemR = max(1.4, majorR * (nuclear ? 0.34 : 0.24));
                depth += smokeDepth(p0, sunDir, vec3(0.0, stemTop * 0.5, 0.0), vec3(stemR * 1.2, stemTop * 0.6, stemR * 1.2),
                        thickness * 0.6 * stemGrow, soft, ragged);
            }
        }
    } else if (style == 2) {
        float colR = max(3.5, majorR * 1.35);
        float colH = max(6.0, min(28.0, capY * 0.85 + ageSec * 1.1));
        depth = smokeDepth(p0, sunDir, vec3(0.0, colH * 0.52, 0.0), vec3(colR, colH * 0.58, colR),
                cloudDensity(style, nuclear, max(colR * 1.8, colH * 0.72)) * 0.5, soft, ragged);
    } else if (style == 0) {
        float colR = max(1.4, majorR * 1.10);
        float colH = max(2.0, capY * 1.12);
        // The same lobes, thinning at the same pace, as the cloud in sampleGroundBurst
        placeBurstLobes(colR, colH, surfaceContact, phase, smokeDrift(ageSec));
        float foot = mix(1.0, 0.6, smoothstep(2.0, 7.0, ageSec));
        float thickness = cloudDensity(style, nuclear, max(colR * 2.2, colH * 0.6)) * 0.4 * foot
                * exp(-max(0.0, ageSec - 3.5) / 3.8) * smoothstep(0.05, 0.6, ageSec);
        for (int k = 0; k < 5; k++) {
            float lobe = burstLobes[k].w * 1.12;
            depth += smokeDepth(p0, sunDir, burstLobes[k].xyz, vec3(lobe, lobe * 1.1, lobe), thickness, soft, ragged);
        }
    }

    // Incandescent young fireballs illuminate rather than shadow; shadow deepens as the cloud cools
    float coolGate = 1.0 - 0.72 * smoothstep(0.32, 0.92, fbStr);
    return clamp((1.0 - exp(-depth * globalFade)) * coolGate, 0.0, 0.92);
}

// Raytraces direct blast-light visibility [0..1] from surface pixel hitRel toward fireball lightPos:
//   1. Strict Lambertian back-face rejection (light never wraps around 90-degree corners).
//   2. World-locked 3D voxel raytrace through VoxelOccSampler (exact walls, roofs, closed hatches & corners).
//   3. Distant 8-step jittered terrain-heightmap raymarch for hills/ridges beyond the local voxel box.
float traceBlastLightVis(
        vec3 hitRel, vec3 voxRayStart, vec3 startVox, vec3 surfN, bool hasValidNormal,
        vec3 lightPos, vec3 blastOriginRel,
        int blastIdx, float terrainSpan, bool surfaceContact) {
    vec3 toLight = lightPos - hitRel;
    float dist = length(toLight);
    if (dist < 0.5) {
        return 1.0;
    }
    vec3 lDir = toLight / dist;

    // 1. Strict Lambertian facing — zero back-face leak around corners
    float ndl = hasValidNormal ? dot(surfN, lDir) : 0.70;
    float lambert = smoothstep(-0.02, 0.08, ndl) * max(0.0, ndl);
    if (lambert <= 0.002) {
        return 0.0;
    }

    // 2. Exact deterministic 3D voxel DDA (zero temporal flicker along shaft lips & corners)
    float voxelExitDist = 0.0;
    if (startVox.z > 0.5) {
        float ddaMax = max(0.0, dist - 1.0);
        vec3 dda = traceVoxelDda(voxRayStart, lDir, ddaMax, 80);
        if (dda.x < 0.5) {
            return 0.0;
        }
        voxelExitDist = dda.y;
        if (dda.y < ddaMax && lDir.y > 0.05 && (voxRayStart.y + lDir.y * dda.y) >= (VoxelOrigin.y + float(VOX_DIMS.y) - 0.5) && dda.z < 0.5) {
            return 0.0;
        }
    }

    // 3. Distant terrain-heightmap raymarch (off-screen hills & ridges beyond the local voxel box)
    float vis = 1.0;
    if (surfaceContact) {
        vec3 hitLocal = hitRel - blastOriginRel;
        float startGroundY = sampleLocalTerrainY(hitLocal.xz, blastIdx, terrainSpan);
        float belowGround = startGroundY - hitLocal.y;
        if (voxelExitDist <= 0.0 && belowGround > 0.35 && startVox.z < 0.5) {
            float horizTravel = belowGround / max(0.08, lDir.y);
            if (lDir.y <= 0.08 || horizTravel > 2.2) {
                vis *= smoothstep(1.6, 0.35, belowGround);
            }
        }
        if (vis > 0.01) {
            float maxRay = min(dist, terrainSpan * 1.45);
            for (int s = 0; s < 8; s++) {
                float frac = (float(s) + 0.5) / 8.0;
                float tStep = max(voxelExitDist, frac * frac * maxRay);
                if (tStep >= dist - 1.5) {
                    break;
                }
                vec3 q = hitLocal + lDir * tStep + vec3(0.0, 0.30, 0.0);
                if (abs(q.x) < terrainSpan * 0.98 && abs(q.z) < terrainSpan * 0.98) {
                    float gY = sampleLocalTerrainY(q.xz, blastIdx, terrainSpan);
                    float penWidth = 0.65 + tStep * 0.045;
                    float clear = smoothstep(-penWidth * 0.5, penWidth, q.y - gY);
                    vis = min(vis, clear);
                    if (vis < 0.01) {
                        break;
                    }
                }
            }
        }
    }

    return lambert * vis;
}

// Dust blown into caves, tunnels and shafts by the blast wind: arrives just behind the shock front, pushes a
// few blocks in from the opening, then hangs and settles. Returns premultiplied colour + opacity.
vec4 marchCaveDust(
        int blastIdx, vec3 rd, float sceneDist, float jitter, vec3 dustCol, vec3 daylightCol, vec3 fireCol) {
    int base = blastIdx * 7;
    vec4 b0 = Blasts[base];
    vec4 b1 = Blasts[base + 1];
    vec4 b3 = Blasts[base + 3];
    vec4 b4 = Blasts[base + 4];
    bool nuclear = (int(b0.w + 0.5) & 64) != 0;
    float ageSec = b3.x;

    float reachR = max(b3.w, 1.0); // farthest the shock front travels
    float maxDepth = nuclear ? 11.0 : 6.0;

    const int STEPS = 24;
    float tEnd = min(sceneDist, 40.0);
    float dt = tEnd / float(STEPS);
    vec3 accum = vec3(0.0);
    float trans = 1.0;
    for (int s = 0; s < STEPS; s++) {
        float t = (float(s) + jitter) * dt;
        vec3 pRel = rd * t;
        ivec3 cell = ivec3(floor(pRel - VoxelOrigin.xyz));
        if (!insideVoxelBox(cell)) {
            continue;
        }
        float nearestDust = fetchVoxel(cell).a;
        if (nearestDust <= 0.0 || nearestDust >= 0.999) {
            continue; // sealed off, or outdoors where the main surge volume already draws dust
        }
        vec3 p = pRel - b0.xyz;
        float dist = length(p.xz);
        float localAge = ageSec - (0.3 + dist / 343.0);
        float gust = 1.0 - smoothstep(0.30, 0.95, dist / reachR);
        if (localAge <= 0.0 || gust <= 0.01) {
            continue;
        }
        vec3 exposure = sampleExposure(pRel);
        float depth = (1.0 - exposure.y) * EXPOSURE_REACH;
        float front = maxDepth * (1.0 - exp(-localAge / 1.6)) * (0.45 + 0.55 * gust);
        float body = 1.0 - smoothstep(front * 0.25, front, depth);
        if (body <= 0.001) {
            continue;
        }
        // Scrolling the noise along the depth axis reads as dust streaming inward
        vec3 c = p / 7.0 + vec3(0.0, 0.10 * depth - 0.16 * min(localAge, 8.0) - 0.01 * localAge, Blasts[base + 6].z);
        float billow = noiseVol(c).r;
        float settle = exp(-max(0.0, localAge - 5.0) / 7.0);
        float dens = body * settle * gust * b4.y * (0.15 + 1.25 * billow * billow);
        float stepAlpha = 1.0 - exp(-dens * (nuclear ? 0.42 : 0.26) * dt);
        float lit = lightFraction(exposure.x);
        vec3 dust = dustCol * (daylightCol * lit + 0.015) + dustCol * fireCol * lit;
        accum += trans * dust * stepAlpha;
        trans *= 1.0 - stepAlpha;
    }
    return vec4(accum, 1.0 - trans);
}

void main() {
    vec2 uv = texCoord;
    vec2 centered = uv - 0.5;
    float aspect = ScreenAndTime.x / max(ScreenAndTime.y, 1.0);
    vec2 aspectDelta = vec2(centered.x * aspect, centered.y);
    float radialDist = length(aspectDelta);
    vec2 radialDir = radialDist > 1e-4 ? (aspectDelta / radialDist) : vec2(0.0);

    // Exact camera world ray & scene depth (reversed-Z: sky = 0.0, near = 1.0)
    // Land drawn by another mod may only be in the depth of solid things. Nearer is greater.
    float rawDepth = max(texture(DepthSampler, uv).r, texture(CLOUD_DEPTH, uv).r);
    bool hasSceneHit = rawDepth > 0.00001;
    vec3 pNear = reconstructRelWorldPos(uv, 0.8);
    vec3 pFar = reconstructRelWorldPos(uv, 0.1);
    vec3 rd = normalize(pFar - pNear);
    vec3 hitRel = hasSceneHit ? reconstructRelWorldPos(uv, rawDepth) : (rd * SKY);
    float sceneDist = hasSceneHit ? length(hitRel) : SKY;
    float farLand = texture(FarSampler, uv).r;
    if (farLand > 1.0 && sceneDist > COARSE) {
        hasSceneHit = true;
        sceneDist = farLand;
        hitRel = rd * farLand;
    }

    int blastCount = int(ShockwaveAndCounts.z + 0.5);
    bool writeThermalAlpha = ShockwaveAndCounts.w > 1.5;
    float dayLight = writeThermalAlpha ? (ShockwaveAndCounts.w - 2.0) : ShockwaveAndCounts.w;
    float blastThermalHeat = 0.0;
    vec3 camVox = sampleVoxelOcc(vec3(0.0));
    bool camUnderRoof = (camVox.z > 0.5) && (camVox.y < 0.5);
    // 1 outdoors, fading to 0 as the camera goes deeper into cover
    float camOutdoors = lightFraction(sampleExposure(vec3(0.0)).x);
    vec3 sunDir = normalize(SunAndAmbient.xyz);

#ifdef SMOKE_PASS
    vec3 col = textureLod(InSampler, uv, 0.0).rgb;
#else
    // 1. Air refraction: compressed air at the shock front bends light like a thin glass shell, and hot
    //    gas shimmers above the fire
    vec2 refractUv = uv;
    float shockGlint = 0.0;
    float shockLine = 0.0;
    vec3 uvRight = normalize(reconstructRelWorldPos(uv + vec2(0.01, 0.0), 0.1) - pFar);
    vec3 uvUp = normalize(reconstructRelWorldPos(uv + vec2(0.0, 0.01), 0.1) - pFar);
    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 7;
        vec4 b0 = Blasts[base];
        vec4 b3 = Blasts[base + 3];
        vec4 b4 = Blasts[base + 4];
        int packed = int(b0.w + 0.5);
        int style = packed & 15;
        bool surfaceContact = (packed & 32) != 0;
        bool nuclear = (packed & 64) != 0;
        float fbR = Blasts[base + 1].w;
        float shockR = b3.z;
        float shockMaxR = b3.w;
        float tClosest = dot(b0.xyz, rd);

        if (style != 4 && shockR > 2.0 && shockR < shockMaxR && b4.x > 0.45 && tClosest > 0.0) {
            // Light crossing the shell edge-on passes through the most compressed air, so the rim bends hardest
            float thickness = max(1.2, fbR * 0.16) + shockR * 0.035;
            vec3 fromCentre = rd * tClosest - b0.xyz;
            float missDist = length(fromCentre);
            float x = (shockR - missDist) / thickness;
            vec2 hit = intersectSphere(rd, b0.xyz, shockR);
            if (x > 0.0 && x < 7.0 && hit.x > 1.0 && hit.x < sceneDist) {
                vec3 shellP = rd * hit.x;
                float seen = 1.0;
                if (surfaceContact) {
                    vec3 shellLocal = shellP - b0.xyz;
                    seen = smoothstep(-0.2, 1.8, shellLocal.y - sampleLocalTerrainY(shellLocal.xz, i, getTerrainSpan(i)));
                }
                vec3 shellVox = sampleVoxelOcc(shellP);
                if (shellVox.z > 0.5 && shellVox.y < 0.5) {
                    seen = 0.0;
                }
                // Overpressure falls off roughly with distance from the fireball
                float source = max(fbR, style == 0 ? Blasts[base + 6].y : 0.0);
                float fade = min(1.0, 5.0 * source / shockR) * smoothstep(1.0, 0.60, shockR / shockMaxR);
                // Pressure spike at the front, then the weaker suction phase behind it bends light back
                float lens = smoothstep(0.0, 0.35, x) * (exp(-x * 1.1) - 0.10 * exp(-x * 0.35));
                vec3 outward = fromCentre / max(missDist, 0.01);
                vec2 dirUv = vec2(dot(outward, uvRight) / aspect, dot(outward, uvUp));
                float strength = (nuclear ? 0.050 : 0.026) * fade * seen;
                refractUv -= dirUv * lens * strength;
                shockLine += smoothstep(0.0, 0.25, x) * exp(-x * 2.2) * fade * seen * (nuclear ? 0.50 : 0.28);
                shockGlint += lens * fade * seen * (nuclear ? 0.30 : 0.15);
            }
        }

        // Rising hot air above the fire and young smoke
        float heat = max(b4.z, exp(-b3.x / (nuclear ? 14.0 : 2.5)) * 0.7);
        if (style <= 2 && heat > 0.02 && fbR > 0.5) {
            // The hottest air on the way to whatever is seen here
            float tHot = clamp(tClosest, 0.0, sceneDist);
            vec3 q = rd * tHot - b0.xyz - vec3(0.0, Blasts[base + 5].x, 0.0);
            q.y *= q.y > 0.0 ? 0.45 : 1.0;
            // Air close to the eye bends the view of nothing
            float amount = heat * exp(-dot(q, q) / (fbR * fbR * 3.2)) * smoothstep(0.0, 14.0, tHot);
            if (amount > 0.002) {
                vec3 c = (rd * tHot - b0.xyz) / (fbR * 1.6) - vec3(0.0, ScreenAndTime.z * 0.55, 0.0);
                vec2 wobble = unpackCurl(noiseVol(c)).xy;
                refractUv += wobble * amount * 0.45 * fbR / max(tHot, 8.0) * vec2(0.10 / aspect, 0.10);
            }
        }
    }
    // Shimmer in the exhaust behind jet engines
    for (int i = 0; i < 4; i++) {
        vec4 nozzle = HeatJets[i * 2];
        vec4 jet = HeatJets[i * 2 + 1];
        if (nozzle.w <= 0.0) break;
        // Closest approach between the line of sight and the jet's axis
        float along = dot(rd, jet.xyz);
        float s = clamp((dot(nozzle.xyz, rd) * along - dot(nozzle.xyz, jet.xyz)) / max(1.0 - along * along, 1e-3), 0.0, jet.w);
        vec3 onAxis = nozzle.xyz + jet.xyz * s;
        float t = dot(onAxis, rd);
        if (t < 0.5 || t > sceneDist) continue;
        float width = nozzle.w * (1.0 + 2.2 * s / jet.w);
        float off = length(rd * t - onAxis) / width;
        float amount = exp(-off * off) * (1.0 - s / jet.w) * smoothstep(0.0, 0.3, s);
        if (amount > 0.01) {
            vec3 c = (rd * t - onAxis) / (width * 3.0) - jet.xyz * (ScreenAndTime.z * 2.6 - s * 0.22);
            refractUv += unpackCurl(noiseVol(c)).xy * amount * width / t * vec2(0.42 / aspect, 0.42);
        }
    }
    refractUv = clamp(refractUv, 0.001, 0.999);

    // 2. Screen-space shockwave camera ripple
    float rippleStrength = ShockwaveAndCounts.x;
    float rippleProg = ShockwaveAndCounts.y;
    rippleStrength *= camOutdoors * camOutdoors; // the air shock does not follow the player into cover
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

#endif

    // 4. Dynamic 3D Global Illumination (Terrain, Cliffs, Water & Structures) + Aerial Atmospheric Glow
    float nightBoost = mix(2.25, 1.05, clamp(dayLight, 0.24, 1.0));
    vec3 surfN = vec3(0.0, 1.0, 0.0);
    bool hasValidNormal = false;
    if (hasSceneHit) {
        vec3 dpx = dFdx(hitRel);
        vec3 dpy = dFdy(hitRel);
        float maxEdge = max(length(dpx), length(dpy));
        // Ignore silhouette depth jumps so block edges never spark bright normal artifacts
        if (maxEdge < max(0.35, sceneDist * 0.045)) {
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

    vec3 voxRayStart = hasSceneHit ? computeVoxelRayStart(hitRel, rd, surfN, hasValidNormal, sceneDist) : vec3(0.0);
    vec3 startVox = hasSceneHit ? sampleVoxelOcc(voxRayStart) : vec3(0.0, 1.0, 0.0);

    // Fraction of outdoor light reaching this surface: the flash enters caves only as brighter daylight
    float surfaceOutdoors = 1.0;
    if (hasSceneHit && VoxelOrigin.w > 0.5) {
        vec3 exposure = sampleExposure(hitRel + (hasValidNormal ? surfN * 0.5 : -rd * 0.3));
        if (exposure.z > 0.5 && exposure.x <= 0.0) {
            exposure = sampleExposure(hitRel - rd * min(0.6, sceneDist * 0.5));
        }
        surfaceOutdoors = lightFraction(exposure.x);
        if (exposure.z < 0.5) {
            // Beyond the box: from cover, trust only surfaces that daylight already reaches
            float litByDay = smoothstep(0.05, 0.25, dot(col, LUMA));
            surfaceOutdoors = mix(litByDay, 1.0, smoothstep(0.3, 0.8, camOutdoors));
        }
    }

#ifndef SMOKE_PASS
    // 4a-0. Zero-cost analytic sun-directional cloud shadow on sunlit terrain, structures & water
    // (works identically in both Vanilla and Iris shaderpacks without touching the shadow map pass!)
    if (hasSceneHit && blastCount > 0) {
        float sunElevGate = smoothstep(0.08, 0.26, sunDir.y) * smoothstep(0.32, 0.68, dayLight);
        if (sunElevGate > 0.005) {
            float sunLitSurface = hasValidNormal
                    ? smoothstep(-0.10, 0.30, dot(surfN, sunDir))
                    // Far away nearly every edge is too thin to tell, and would stand out as a dark speck
                    : 0.78 * (1.0 - smoothstep(150.0, 500.0, sceneDist));
            bool inVoxelBox = startVox.z > 0.5;
            if (sunLitSurface > 0.01 && inVoxelBox) {
                vec3 sunDda = traceVoxelDda(voxRayStart, sunDir, 56.0, 80);
                if (sunDda.x < 0.5 || sunDda.z < 0.5) {
                    sunLitSurface = 0.0;
                }
            }
            if (sunLitSurface > 0.01) {
                float cloudShadowVis = 1.0;
                for (int i = 0; i < 4; i++) {
                    if (i >= blastCount) break;
                    int base = i * 7;
                    vec4 b0 = Blasts[base];
                    int packed = int(b0.w + 0.5);
                    int style = packed & 15;
                    if (style > 2) continue;
                    vec4 b1 = Blasts[base + 1];
                    vec4 b3 = Blasts[base + 3];
                    vec4 b4 = Blasts[base + 4];
                    vec4 b6 = Blasts[base + 6];
                    bool surfaceContact = (packed & 32) != 0;
                    bool nuclear = (packed & 64) != 0;
                    vec3 hitLocal = hitRel - b0.xyz;
                    float terrainSpan = getTerrainSpan(i);
                    float localGroundY = sampleLocalTerrainY(hitLocal.xz, i, terrainSpan);
                    bool pixelAtSurface = surfaceContact && (hitLocal.y >= localGroundY - 1.5);
                    // Inside an open shaft/tunnel, sunlit patches on the shaft floor/wall still darken
                    // fully when the mushroom cloud blocks the sun, while dark unlit cave rock stays unaffected!
                    float sunlitMask = inVoxelBox
                            ? smoothstep(0.02, 0.10, dot(col, LUMA))
                            : (pixelAtSurface ? 1.0 : smoothstep(0.10, 0.28, dot(col, LUMA)));
                    float sh = analyticPlumeGroundShadow(
                            hitLocal, sunDir, style, surfaceContact, nuclear,
                            b1.x, b1.y, b1.z, b6.y, b3.x, b4.y, b4.z, b6.z) * sunlitMask;
                    cloudShadowVis *= (1.0 - sh);
                }
                float totalShadow = (1.0 - cloudShadowVis) * sunElevGate * sunLitSurface * throughHaze(sceneDist);
                if (totalShadow > 0.002) {
                    // Block warm direct sunlight while preserving cool sky-ambient scatter
                    col *= mix(vec3(1.0), vec3(0.42, 0.48, 0.58), totalShadow);
                }
            }
        }
    }

    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 7;
        vec4 b0 = Blasts[base];
        vec4 b1 = Blasts[base + 1];
        vec4 b4 = Blasts[base + 4];
        vec4 b5 = Blasts[base + 5];
        int packed = int(b0.w + 0.5);
        int style = packed & 15;
        bool surfaceContact = (packed & 32) != 0;
        float plumeScale = b4.x;
        float fbStr = b4.z;
        float skyGlow = b4.w;
        // Conventional blasts: one bright flash, then a fire that daylight easily outshines
        bool chemical = style == 0;
        float rawPower = chemical ? min(1.0, skyGlow + fbStr * 0.40) : max(fbStr, skyGlow * 0.85);
        float lightBoost = chemical ? mix(4.6, 0.38, smoothstep(0.24, 0.85, dayLight)) : nightBoost;
        if (style == 3 || rawPower < 0.01) continue;

        // Light emanates from the (rising) fireball centre, coloured by its blackbody temperature
        vec3 lightPos = b0.xyz + vec3(0.0, style == 4 ? 0.0 : style == 5 ? b5.x : max(style == 0 ? b1.w * 1.3 : 1.5, b5.x), 0.0);
        vec3 fireHot = b5.y > 1.0 ? blackbody(b5.y) : vec3(1.0, 0.62, 0.25);
        vec3 fireCool = b5.y > 1.0 ? blackbody(max(COOL_TEMP_K, b5.y * 0.55)) : vec3(1.0, 0.40, 0.10);
        if (style == 5) { // burning thermite is white, however far its light has come
            fireHot = vec3(1.0, 0.97, 0.90);
            fireCool = vec3(0.94, 0.93, 0.90);
        }

        // 4a. Raytraced terrain-hugging direct blast illumination (hugs ground, stops at walls/hills/corners!)
        if (hasSceneHit) {
            vec3 toLight = lightPos - hitRel;
            float dist = length(toLight);
            if (style == 4) {
                float range = max(260.0, Blasts[base + 3].w * 1.1);
                float skyFace = hasValidNormal ? smoothstep(-0.05, 0.35, surfN.y) : 0.70;
                float atten = exp(-dist / range) * skyGlow * surfaceOutdoors * skyFace * 0.44 * nightBoost;
                col += vec3(0.34, 0.58, 1.0) * atten * (0.42 + 0.58 * col);
            } else {
                float range = chemical ? max(16.0, b1.w * 7.0 + 8.0) : max(34.0, b1.w * 15.0 + plumeScale * 26.0);
                float normD = dist / range;
                float atten = (1.0 / (1.0 + pow(normD, 1.85) * 2.4)) * exp(-normD * 0.48) * rawPower * sqrt(throughHaze(sceneDist));
                if (atten > 0.004) {
                    float directVis = traceBlastLightVis(
                            hitRel, voxRayStart, startVox, surfN, hasValidNormal, lightPos, b0.xyz,
                            i, getTerrainSpan(i), surfaceContact);
                    vec3 fireCol = mix(fireHot, fireCool, clamp(normD * 1.15, 0.0, 1.0));
                    col += fireCol * (atten * directVis * 1.45 * lightBoost) * (chemical ? 0.06 + 1.10 * col + 0.26 * (1.0 - dayLight) : 0.45 + 0.55 * col);

                    // Light scattered off the sky and surrounding ground, arriving through any opening
                    float skyAtten = rawPower / (1.0 + pow(dist / (range * 2.2), 1.6)) * throughHaze(sceneDist);
                    float indoorShare = 1.0 - 0.6 * smoothstep(0.80, 1.0, surfaceOutdoors);
                    col = relight(col, mix(fireCol, vec3(1.0), 0.35),
                            skyAtten * surfaceOutdoors * indoorShare * 0.85 * lightBoost);
                }
            }
        }

        // 4b. Physically exact analytic Mie air-column scattering — STRICTLY OPEN SKY PIXELS ONLY
        //     (never painted over solid terrain, tunnel walls, or underground rock!)
        if (style != 4 && !hasSceneHit) {
            float tLight = dot(lightPos, rd);
            float airRange = max(24.0, b1.w * 10.0 + plumeScale * 20.0);
            float perpDist = length(rd * tLight - lightPos);
            float rInner = max(4.5, airRange * 0.22);
            float rOuter = max(18.0, airRange * 0.90);

            // Closed-form integral of scattered light along the visible air column [0 .. sceneDist]
            float maxT = hasSceneHit ? sceneDist : 900.0;
            float effR = max(rInner, perpDist);
            float colFrac = clamp((atan((maxT - tLight) / effR) - atan(-tLight / effR)) / 3.14159265, 0.0, 1.0);
            float fwdGate = smoothstep(-airRange * 0.6, airRange * 0.25, tLight);

            float innerFlare = 1.0 / (1.0 + pow(perpDist / rInner, 2.2));
            float outerAir = 1.0 / (1.0 + pow(perpDist / rOuter, 1.8));
            vec3 airCol = fireHot * innerFlare * 0.40 + fireCool * outerAir * 0.22;
            float airWeight = rawPower * colFrac * fwdGate * lightBoost * (style == 5 ? 0.22 : 1.0);
            col += airCol * airWeight;
            if (writeThermalAlpha && style != 3) {
                bool isNuke = (packed & 64) != 0;
                float airHeat = (innerFlare * 0.78 + outerAir * 0.38) * rawPower * colFrac * fwdGate * (isNuke ? 1.55 : 0.90);
                blastThermalHeat = max(blastThermalHeat, airHeat);
            }
        }
    }

    col = mix(col, vec3(0.92, 0.96, 1.0) * max(dayLight, 0.1), clamp(shockGlint, 0.0, 0.30));

    // 5. Lay the clouds over the scene (never over a first-person hand/weapon drawn by Iris before this pass)
    if ((blastCount > 0 || GasVolumes[1].w > 0.5) && (!hasSceneHit || sceneDist >= 0.35)) {
        vec2 corner;
        vec4 w = smokeWeights(uv, distanceAt(uv), vec2(textureSize(SmokeSampler, 0)), corner);
        vec4 smoke = blendTexels(SmokeSampler, corner, w);
        // Haze before a cloud lets the scene show through, but that stands for the haze: things behind the cloud do not
        float nearest = SKY;
        for (int i = 0; i < blastCount; i++) {
            if ((int(Blasts[i * 7].w + 0.5) & 256) == 0) nearest = min(nearest, length(Blasts[i * 7].xyz));
        }
        float clear = max(throughHaze(nearest), 0.02);
        float haze = min((1.0 - clear) / clear * (1.0 - smoke.a), smoke.a);
        vec3 without = textureLod(CleanSampler, uv, 0.0).rgb - textureLod(InSampler, uv, 0.0).rgb;
        col = col * smoke.a + smoke.rgb + without * haze;
        if (writeThermalAlpha) {
            blastThermalHeat = max(blastThermalHeat, blendTexels(HeatSampler, corner, w).r);
        }
    }
#else
    float jitter = ign(gl_FragCoord.xy + fract(ScreenAndTime.z) * 19.7);

    col = vec3(0.0);
    float sceneShows = 1.0;

    // 5. TRUE 3D VOLUMETRIC RAYMARCHING: billowed clouds, incandescent fireballs, terrain-following flow
    for (int i = 0; i < 4; i++) {
        if (i >= blastCount) break;
        int base = i * 7;
        vec4 b0 = Blasts[base];
        vec4 b1 = Blasts[base + 1];
        vec4 b2 = Blasts[base + 2];
        vec4 b3 = Blasts[base + 3];
        vec4 b4 = Blasts[base + 4];
        vec4 b5 = Blasts[base + 5];
        vec4 b6 = Blasts[base + 6];

        int packed = int(b0.w + 0.5);
        int style = packed & 15;
        bool maritime = (packed & 16) != 0;
        bool surfaceContact = (packed & 32) != 0;
        bool nuclear = (packed & 64) != 0;

        float capY = b1.x;
        float majorR = b1.y;
        float minorR = b1.z;
        float fbR = b1.w;
        // Airborne dust reads greyer than the ground it came from
        vec3 dustCol = mix(vec3(dot(b2.rgb, LUMA)), b2.rgb, 0.6);
        float coreHeat = b2.a;
        float ageSec = b3.x;
        float plumeScale = b4.x;
        float globalFade = b4.y;
        float fbStrength = b4.z;
        float skyGlow = b4.w;
        float fbCenterY = b5.x;
        float fbTempK = b5.y;
        float soot = b5.z;
        float no2Tint = b5.w;
        float rollAngle = b6.x;
        float capFlatten = b6.y;
        float burstR = max(b6.y, 0.6); // conventional blasts reuse the slot (see BlastPostEffect)
        float phase = b6.z;
        float fbTurb = b6.w;
        float terrainSpan = getTerrainSpan(i);
        float minDrop = getTerrainDrop(i); // <= 0, captures deepest valley below origin!

        if (globalFade <= 0.005) continue;
        if ((packed & 256) != 0) continue; // drawn by CloudPictures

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

        bool hasFire = style != 3 && fbTempK > 1.0;
        bool fireballLive = hasFire && style != 5 && fbStrength > 0.005 && fbR > 0.4;
        vec3 fbCenterLocal = vec3(0.0, fbCenterY, 0.0);
        float fbRad = fbR;

        // Tight bounding sphere (expanded downward by minDrop so downhill valleys are never clipped!)
        vec3 boundCenter;
        float boundR;
        float featureStep;
        if (style == 1) {
            float capOuter = capRingRadius(majorR, capFlatten, nuclear) + minorR * (nuclear ? 2.5 : 1.6); // room for the veil
            if (surfaceContact) {
                float downhillMax = clamp(-minDrop * 1.25, 0.0, 28.0) + 14.0;
                float surgeR = (majorR * 0.85 + min(ageSec, 18.0) * (2.1 + 0.85 * sqrt(plumeScale))) * 1.38 + downhillMax + minorR * 1.6;
                float topY = capY + minorR * 2.7;
                float botY = min(-6.0, minDrop - 6.0);
                float midY = 0.5 * (topY + botY);
                boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
                boundR = max((topY - botY) * 0.62, max(capOuter + minorR, surgeR * 0.96));
            } else {
                boundCenter = b0.xyz + vec3(0.0, capY, 0.0);
                boundR = capOuter + minorR;
            }
            featureStep = max(0.35, minorR * 0.14);
        } else if (style == 3) {
            float spread = clamp(5.0 + plumeScale * 4.5 + ageSec * 1.05 + clamp(-minDrop * 1.15, 0.0, 18.0), 5.0, 32.0);
            float midY = 0.5 * (7.0 + minDrop);
            boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
            boundR = max(spread + 4.0, (10.0 - minDrop) * 0.7);
            featureStep = 0.8;
        } else if (style == 2) {
            float spread = max(4.5, majorR * 1.85) + clamp(-minDrop * 0.5, 0.0, 8.0);
            float height = max(6.0, min(28.0, capY * 0.85 + ageSec * 1.1));
            float midY = 0.5 * (height + minDrop);
            boundCenter = b0.xyz + vec3(0.0, midY, 0.0);
            boundR = max(spread * 1.35, (height - minDrop) * 0.72);
            featureStep = max(0.35, spread * 0.12);
        } else if (style == 5) {
            float r = max(4.0, majorR * 1.4 + min(ageSec, 6.0) * 1.1);
            boundCenter = b0.xyz;
            boundR = r * 1.6;
            featureStep = max(0.35, r * 0.15);
        } else {
            float r = max(1.4, majorR * 1.10);
            float h = max(2.0, capY * 1.12);
            float reach = surfaceContact ? burstR * 4.9 : 0.0; // dust ring and highest thrown earth
            float topReach = max(h + r, surfaceContact && ageSec < 3.4 ? burstR * 4.6 : 0.0);
            float botY = surfaceContact ? min(-4.0, minDrop - 4.0) : -r * 1.6;
            boundCenter = b0.xyz + vec3(0.0, 0.5 * (topReach + botY), 0.0) + smokeDrift(ageSec) * 0.4;
            boundR = length(vec2(max(r * 2.1 + length(smokeDrift(ageSec)) * 0.6, reach), 0.5 * (topReach - botY)));
            featureStep = max(0.25, r * 0.16);
            placeBurstLobes(r, h, surfaceContact, phase, smokeDrift(ageSec));
        }
        if (fireballLive) {
            boundR = max(boundR, length(b0.xyz + fbCenterLocal - boundCenter) + fbRad * 1.80);
        }

        vec2 hit = intersectSphere(rd, boundCenter, boundR);
        float tMin = max(0.25, hit.x);
        float tMax = min(sceneDist, hit.y);
        // A line of sight that misses the cloud still passes through the glow around the fire
        bool missed = tMin >= tMax;
        if (missed && !fireballLive) {
            continue;
        }

        const int MAX_STEPS = 80;
        float marchLen = max(tMax - tMin, 0.0);
        float dtIn = max(featureStep, marchLen / 72.0);
        float t = tMin + dtIn * jitter;

        vec3 accumLight = vec3(0.0);
        vec3 accumEmit = vec3(0.0);
        float accumThermal = 0.0;
        float transmittance = 1.0;
        float ageFrac = clamp(b3.y, 0.0, 1.0);
        bool isThermalCloud = (style != 3) && (hasFire || nuclear || style == 1 || style == 2 || style == 5);

        float heatR = max(2.0, max(fbR * 1.35, majorR * 1.15));
        vec3 fireRadiance = hasFire ? incandescence(fbTempK) : vec3(0.0);
        // Light the fire casts onto surrounding smoke (underlit orange cap, glowing stem)
        float fireLightPower = hasFire ? (fbStrength * 1.25 + coreHeat * 0.35) * (maritime ? 0.48 : 1.0) : 0.0;

        vec3 baseAlbedo;
        if (style == 3) {
            baseAlbedo = vec3(0.58, 0.74, 0.24);
        } else if (style == 2) {
            baseAlbedo = vec3(0.11, 0.11, 0.12);
        } else if (style == 5 || maritime) {
            baseAlbedo = vec3(0.93, 0.96, 0.99);
        } else if (nuclear) {
            // Grey-white condensation cap, NO2 reddish-brown while young
            baseAlbedo = mix(vec3(0.70, 0.68, 0.66), vec3(0.56, 0.35, 0.24), no2Tint);
        } else {
            // Conventional HE & dust clouds: dusty warm grey-earth with charcoal soot pockets (lighter and
            // airier than an impenetrable coal-black nuclear chimney).
            baseAlbedo = style == 1 ? mix(dustCol * 0.84, vec3(0.44, 0.42, 0.40), 0.50)
                    : mix(dustCol * 0.75, vec3(0.34, 0.325, 0.31), 0.60);
            baseAlbedo = mix(baseAlbedo, vec3(0.17, 0.16, 0.155), soot * (0.20 + 0.55 * coreHeat) * (style == 0 ? 0.72 : 0.45));
        }

        float densityScale = cloudDensity(style, nuclear, boundR);
        float fbExt = 3.2 / max(0.5, fbRad);
        float lightStep0 = (style == 1) ? max(0.8, minorR * 0.25) : max(0.6, featureStep * 1.3);

        float cosSun = dot(rd, sunDir);
        float phaseFn = clamp(0.5 + 0.5 * mix(hg4pi(cosSun, 0.55), hg4pi(cosSun, -0.25), 0.35), 0.6, 2.4);
        // A low sun is orange under a purple sky. By night sunDir is the way to the moon
        float sunset = (1.0 - smoothstep(0.08, 0.42, sunDir.y)) * smoothstep(0.40, 0.60, dayLight);
        vec3 sunCol = mix(vec3(1.05, 0.98, 0.90), vec3(1.42, 0.70, 0.32), sunset) * dayLight;
        vec3 ambSky = mix(vec3(0.30, 0.34, 0.42), vec3(0.36, 0.29, 0.38), sunset) * dayLight;
        float topY = (style == 1) ? capY + minorR : max(2.2, capY * 1.15);

        for (int s = 0; s < MAX_STEPS; s++) {
            if (missed || t >= tMax || transmittance < 0.02) {
                break;
            }
            vec3 pRel = rd * t;
            vec3 p = pRel - b0.xyz;
            // Near the camera, clouds thin out over a few blocks into cover and never enter sealed rooms
            ivec3 voxCell = ivec3(floor(pRel - VoxelOrigin.xyz));
            bool inVoxels = VoxelOrigin.w > 0.5 && insideVoxelBox(voxCell);
            float sampleGroundY = surfaceContact ? sampleLocalTerrainY(p.xz, i, terrainSpan) : -1e4;
            float pitAtten = 1.0;
            if (inVoxels) {
                float dustExposure = fetchVoxel(voxCell).a;
                if (dustExposure <= 0.0) {
                    t += dtIn;
                    continue;
                }
                pitAtten = exp(-(1.0 - dustExposure) * EXPOSURE_REACH / 2.5);
            } else if (surfaceContact) {
                if (p.y < sampleGroundY - 2.0) {
                    t += dtIn;
                    continue;
                }
                pitAtten = mix(1.0, smoothstep(-2.0, -0.4, p.y - sampleGroundY),
                        smoothstep(-0.2, -0.8, p.y - sampleGroundY));
            }

            float dens = 0.0;
            float collar = 0.0;
            float hint = 0.0;
            float capW = 0.0;
            float earthShare = 0.0;
            if (style == 1) {
                vec4 mv = sampleMushroomVolume(p, capY, majorR, minorR, capFlatten, rollAngle, plumeScale, ageSec,
                        surfaceContact, nuclear, i, terrainSpan, phase, false);
                dens = mv.x;
                collar = mv.y;
                hint = mv.z;
                capW = mv.w;
            } else if (style == 3) {
                dens = sampleToxicGasVolume(p, ageSec, plumeScale, i, terrainSpan, false);
            } else if (style == 2) {
                dens = sampleNapalmVolume(p, capY, majorR, ageSec, i, terrainSpan, phase, false);
            } else if (style == 5) {
                dens = sampleThermiteBurstVolume(p, majorR, ageSec, phase, false);
            } else {
                vec3 dv = sampleGroundBurst(p, capY, majorR, burstR, ageSec, surfaceContact, i, terrainSpan, phase, false);
                earthShare = dv.z;
                // A fuel-air burst burns above the ground rather than digging into it
                dens = dv.x * ((packed & 128) != 0 ? 1.0 - 0.88 * earthShare : 1.0);
                hint = dv.y;
            }

            vec3 fb = vec3(0.0);
            if (fireballLive) {
                float fbDist = length(p - fbCenterLocal);
                hint = min(hint, fbDist - fbRad * 1.78);
                fb = sampleFireball(p, fbCenterLocal, fbRad, fbTurb, fbStrength, ageSec, phase, nuclear, false);
                fb.x *= smoothstep(0.0, 0.12, fbStrength) * pitAtten;
                fb.x *= surfaceContact ? smoothstep(-1.4, 0.2, p.y - sampleGroundY) : 1.0;
                // The fireball displaces the smoke it is made of; dark smoke coils around the outside as it burns.
                float near = exp(-max(0.0, fbDist - fbRad) / max(0.8, fbRad * 0.85));
                dens *= (1.0 - fb.x * 0.94) * (1.0 - 0.72 * fbStrength * near);
            }
            dens *= pitAtten;

            // Dust is thin and soft, so it does not need the short steps that the cloud does
            float dt = style == 0 ? clamp(burstCloudGap, dtIn, dtIn * 1.6) : dtIn;
            float depthEdge = clamp((sceneDist - t) / max(0.8, dtIn * 1.4), 0.0, 1.0);
            float sigS = (dens + collar) * globalFade * densityScale * depthEdge;
            float sigF = fb.x * fbExt * depthEdge;
            float sigT = sigS + sigF;

            if (sigT > 0.004) {
                // --- Smoke: multi-tap sun shadow, multiple-scattering approximation, powder, phase ---
                vec3 smokeCol = vec3(0.0);
                vec3 smokeEmit = vec3(0.0);
                if (sigS > 0.0005) {
                    float od = 0.0;
                    vec3 pS = p;
                    float ls = lightStep0;
                    int taps = earthShare > 0.6 ? 1 : 3;
                    for (int k = 0; k < taps; k++) {
                        pS += sunDir * ls;
                        float sd;
                        if (style == 1) {
                            sd = sampleMushroomVolume(pS, capY, majorR, minorR, capFlatten, rollAngle, plumeScale, ageSec,
                                    surfaceContact, nuclear, i, terrainSpan, phase, true).x;
                        } else if (style == 3) {
                            sd = sampleToxicGasVolume(pS, ageSec, plumeScale, i, terrainSpan, true);
                        } else if (style == 2) {
                            sd = sampleNapalmVolume(pS, capY, majorR, ageSec, i, terrainSpan, phase, true);
                        } else if (style == 5) {
                            sd = sampleThermiteBurstVolume(pS, majorR, ageSec, phase, true);
                        } else {
                            sd = sampleGroundBurst(pS, capY, majorR, burstR, ageSec, surfaceContact, i, terrainSpan, phase, true).x;
                        }
                        od += sd * ls;
                        ls *= 2.0;
                    }
                    float tau = od * densityScale * globalFade;
                    float ms = (exp(-tau) + 0.45 * exp(-tau * 0.35) + 0.2 * exp(-tau * 0.12)) / 1.65;
                    float powder = 1.0 - exp(-(dens + collar) * 2.5);
                    float heightFrac = clamp((p.y + 2.0) / max(topY + 2.0, 4.0), 0.0, 1.0);

                    vec3 litAlbedo = mix(baseAlbedo, vec3(0.96, 0.98, 1.0), clamp(collar / max(dens + collar, 0.001), 0.0, 1.0));
                    if (style == 1 && surfaceContact && !maritime) {
                        float localGroundY = sampleLocalTerrainY(p.xz, i, terrainSpan);
                        float hAbove = p.y - localGroundY;
                        float stemDust = 1.0 - clamp(hAbove / max(1.0, minorR * 1.1), 0.0, 1.0);
                        // Dust-coloured stem & surge below the cap
                        stemDust = max(stemDust, (1.0 - capW) * 0.65);
                        litAlbedo = mix(litAlbedo, dustCol * 0.85, stemDust);
                    }

                    litAlbedo = mix(litAlbedo, dustCol * 0.55, earthShare);

                    vec3 light = sunCol * ms * phaseFn * (0.55 + 0.45 * powder) * 1.15
                            + ambSky * (0.35 + 0.65 * heightFrac) * (0.55 + 0.45 * exp(-tau * 0.25));

                    if (hasFire && style != 5) {
                        float dFire = length(p - fbCenterLocal);
                        float glow = exp(-dFire / heatR);
                        if (style == 2) {
                            float localGroundY = sampleLocalTerrainY(p.xz, i, terrainSpan);
                            float hAbove = max(0.0, p.y - localGroundY);
                            glow = max(glow * 0.6, exp(-hAbove / 3.8) * exp(-length(p.xz) / max(4.0, majorR * 1.8)) * 0.85 * globalFade);
                        }
                        light += min(fireRadiance * (glow * fireLightPower), vec3(3.0));
                    }
                    smokeCol = litAlbedo * light;

                    // Glowing toroidal core: the cooling fireball still burns fiercely inside the cap folds
                    if (style == 1 && hasFire && coreHeat > 0.01) {
                        vec2 qc = vec2(length(p.xz) - capRingRadius(majorR, capFlatten, nuclear), p.y - capY);
                        float core = exp(-dot(qc, qc) / max(1.0, minorR * minorR * 0.55)) * capW;
                        float emberT = mix(980.0, nuclear ? 1850.0 : 1550.0, coreHeat);
                        float coreT = max(emberT, fbTempK * 0.75);
                        float crevice = 0.55 + 0.75 * (1.0 - clamp(dens, 0.0, 1.0));
                        smokeEmit = incandescence(coreT) * (core * coreHeat * crevice * (nuclear ? 3.2 : 2.2) * (maritime ? 0.4 : 1.0));
                    } else if (style == 2) {
                        float localGroundY = sampleLocalTerrainY(p.xz, i, terrainSpan);
                        float hAbove = max(0.0, p.y - localGroundY);
                        float flame = exp(-hAbove / 2.6) * exp(-length(p.xz) / max(4.0, majorR * 1.8)) * globalFade;
                        smokeEmit = incandescence(1350.0) * (flame * 2.2);
                    }
                }

                // --- Fireball: blackbody source function, soot lanes absorb and darken ---
                vec3 fbCol = vec3(0.0);
                vec3 fbEmit = vec3(0.0);
                if (sigF > 0.0005) {
                    float sootVeil = clamp(soot * 1.25, 0.0, 0.92) * fb.z * (0.28 + 0.72 * fbTurb);
                    float T = fbTempK * fb.y * (1.0 - 0.22 * sootVeil);
                    float boost = nuclear ? (1.8 + 4.5 * fbStrength)
                            : (style == 0 ? 0.35 + 0.45 * fbStrength + 7.0 * exp(-ageSec / 0.09) : 1.3 + 2.8 * fbStrength);
                    fbEmit = incandescence(T) * boost * (1.0 - 0.90 * sootVeil) * (maritime ? 0.55 : 1.0);
                    // Flame itself barely scatters; curling soot lanes are jet-black
                    fbCol = mix(vec3(0.08, 0.07, 0.06), vec3(0.015), sootVeil) * (ambSky + sunCol * 0.5);
                }

                float invSig = 1.0 / sigT;
                vec3 sampleScatter = (smokeCol * sigS + fbCol * sigF) * invSig;
                vec3 sampleEmit = (smokeEmit * sigS + fbEmit * sigF) * invSig;

                float stepAlpha = 1.0 - exp(-sigT * dt);
                accumLight += transmittance * sampleScatter * stepAlpha;
                accumEmit += transmittance * sampleEmit * stepAlpha;
                if (writeThermalAlpha && isThermalCloud) {
                    // Exact 3D turbulent billowing cloud thermal radiance (fireball + incandescent crevices + hot buoyant gas)
                    float smokeCool = pow(max(0.0, 1.0 - ageFrac), nuclear ? 0.95 : 1.35);
                    float regionTemp = (style == 1)
                            ? mix(0.32, 0.72, clamp(capW * 0.75 + 0.25, 0.0, 1.0))
                            : (style == 2 ? 0.78 : (style == 5 ? 0.85 : 0.48));
                    float smokeHeat = (nuclear ? 0.22 : 0.08) + regionTemp * smokeCool * (nuclear ? 1.05 : 0.88);
                    smokeHeat = max(smokeHeat, clamp(length(smokeEmit) * 0.52, 0.0, 1.0));
                    // Dark billowing creases cool slightly at edges while glowing core folds blaze hot
                    float foldShade = 0.76 + 0.28 * clamp(length(smokeCol) * 1.1, 0.0, 1.0);
                    float sHeat = clamp(smokeHeat * foldShade, 0.0, 1.0);
                    float fHeat = 1.0; // Incandescent plasma fireball is pure white-hot
                    float sampleHeat = (sHeat * sigS + fHeat * sigF) * invSig;
                    accumThermal += transmittance * sampleHeat * stepAlpha;
                }
                transmittance *= (1.0 - stepAlpha);
                t += dt;
            } else {
                // Empty-space skipping via the conservative SDF hint
                t += max(dt, hint * 0.8);
            }
        }

        // Far away, haze lies before the cloud. What is behind shows through instead, which has the colour of the haze
        // under any shader pack. Fire cuts through haze better than daylight on smoke does.
        float clear = throughHaze(length(boundCenter));
        float seenThrough = mix(1.0, transmittance, clear);
        col = col * seenThrough + accumLight * clear + toneMapEmission(accumEmit) * sqrt(clear);
        sceneShows *= seenThrough;
        if (writeThermalAlpha && isThermalCloud) {
            blastThermalHeat = max(blastThermalHeat, clamp(accumThermal, 0.0, 1.0));
        }

        // Subtle glare/bloom around a live fireball (camera & eye scatter), tinted by its temperature
        if (fireballLive) {
            vec3 fbCenter = b0.xyz + fbCenterLocal;
            // Looking away, the nearest point of the view is the eye itself, so the glow has no edge to fly through
            float tFb = max(dot(fbCenter, rd), 0.0);
            {
                float fbDepthGate = hasSceneHit ? smoothstep(tFb - 1.5, tFb + 4.5, sceneDist) : 1.0;
                if (camUnderRoof && hasSceneHit && surfaceOutdoors < 0.5 && dot(accumEmit, accumEmit) < 0.0001) {
                    fbDepthGate = 0.0;
                }
                if (fbDepthGate > 0.002) {
                    float perpDist = length(rd * tFb - fbCenter);
                    // Nuclear plasma is blinding: much wider, stronger glare than a chemical fireball
                    float normD = perpDist / max(0.8, style == 0 ? max(fbRad, burstR * 0.8) * 1.9 : fbRad * (nuclear ? 2.8 : 1.9));
                    if (normD < 2.5) {
                        vec3 glareCol = mix(toneMapEmission(fireRadiance * 1.2), vec3(1.0, 0.95, 0.86), style == 0 ? exp(-ageSec / 0.12) : 0.0)
                                * (style == 0 ? 0.25 + 0.75 * exp(-ageSec / 0.15) : 1.0);
                        float flashWiden = style == 0 ? exp(-ageSec / 0.10) : 0.0;
                        float halo = exp(-normD * normD * (2.0 - 1.5 * flashWiden)) * (1.0 + 2.2 * flashWiden) * fbStrength * (maritime ? 0.20 : (nuclear ? 0.85 : 0.42)) * fbDepthGate;
                        col += glareCol * halo * (0.4 + 0.6 * transmittance);
                        if (writeThermalAlpha) {
                            float thHalo = exp(-normD * normD * (nuclear ? 1.15 : 1.75)) * fbStrength * (nuclear ? 1.65 : 0.95) * fbDepthGate;
                            blastThermalHeat = max(blastThermalHeat, thHalo);
                        }
                    }
                }
            }
        }
    }

    // 5a. Dust blown into caves, tunnels and shafts
    if (VoxelOrigin.w > 0.5) {
        for (int i = 0; i < 4; i++) {
            if (i >= blastCount) break;
            int base = i * 7;
            int packed = int(Blasts[base].w + 0.5);
            int style = packed & 15;
            bool maritime = (packed & 16) != 0;
            bool surfaceContact = (packed & 32) != 0;
            if (style > 1 || maritime || !surfaceContact) continue;
            vec4 b2 = Blasts[base + 2];
            vec4 b4 = Blasts[base + 4];
            vec3 dustCol = mix(vec3(dot(b2.rgb, LUMA)), b2.rgb, 0.6);
            vec3 fireCol = blackbody(max(COOL_TEMP_K, Blasts[base + 5].y)) * max(b4.z, b4.w * 0.85) * 0.8;
            vec4 dust = marchCaveDust(i, rd, sceneDist, jitter, dustCol, vec3(0.80, 0.82, 0.86) * dayLight, fireCol);
            col = col * (1.0 - dust.a) + dust.rgb;
            sceneShows *= 1.0 - dust.a;
        }
    }

    // 5b. INDOOR/OUTDOOR DOOR-SEEPING 3D VOXEL GAS & TACTICAL SMOKE VOLUMES
    for (int gi = 0; gi < 4; gi++) {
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

        // A smoke screen over a field: ragged at its edges, and grey where it hides itself from the sun
        float large = smoothstep(44.0, 60.0, g1.x);
        int gSteps = large > 0.5 ? 40 : 24;
        float dt = (tMax - tMin) / float(gSteps);
        float t = tMin + dt * jitter;
        vec3 accum = vec3(0.0);
        float trans = 1.0;
        vec3 invSize = 1.0 / max(g1.xyz, vec3(1.0));
        vec3 gasCol = g2.rgb;
        bool burning = g0.w > 1.001; // see GasVolumePayload.BURNING
        float gFade = burning ? g0.w - 1.0 : g0.w;
        float timeAnim = ScreenAndTime.z;

        for (int s = 0; s < gSteps; s++) {
            if (trans < 0.03) {
                break;
            }
            vec3 wp = rd * t;
            vec3 uvw = (wp - bMin) * invSize;
            float baseD = sampleGasVoxelTrilinear(uvw, gi);
            vec2 rim = min(uvw.xz, 1.0 - uvw.xz); // or it would end in a straight wall
            baseD *= mix(1.0, smoothstep(0.02, 0.16, min(rim.x, rim.y)), large);
            if (baseD > 0.015) {
                // Animated organic billowing detail layered inside the exact door-respecting voxel mask!
                vec3 nPos = (wp - bMin) * 0.24 + vec3(timeAnim * 0.16, -timeAnim * 0.09, timeAnim * 0.12);
                float n = fbm2(nPos);
                float d = baseD * (0.78 + 0.45 * n) * gFade;
                float lumps = 0.0;
                if (large > 0.0) {
                    vec3 lp = wp - bMin + vec3(timeAnim * 0.35, -timeAnim * 0.25, timeAnim * 0.20);
                    // Round billows with creases between them, in three sizes
                    lumps = 0.45 * (1.0 - abs(2.0 * noise3D(lp * 0.10) - 1.0)) + 0.33 * (1.0 - abs(2.0 * noise3D(lp * 0.23 + 7.3) - 1.0)) + 0.22 * n;
                    float eaten = baseD - 1.15 * (1.0 - lumps) * (1.0 - 0.45 * baseD);
                    d = mix(d, min(1.0, 1.9 * pow(max(eaten, 0.0), 1.35)) * gFade, large);
                }
                float depthEdge = clamp((sceneDist - t) / max(0.35, dt * 1.1), 0.0, 1.0);
                d *= depthEdge;

                // Soft directional sun + height shading inside rooms/outdoors
                vec3 uvwSun = ((wp + sunDir * 2.2) - bMin) * invSize;
                float sunD = sampleGasVoxelTrilinear(uvwSun, gi);
                float sunLit = exp(-sunD * 1.7);
                vec3 litCol = gasCol * (vec3(0.42, 0.46, 0.52) + vec3(0.95, 0.94, 0.90) * sunLit * 0.85) * dayLight;
                if (large > 0.0) {
                    float deep = sampleGasVoxelTrilinear((wp + sunDir * 7.0 - bMin) * invSize, gi);
                    float sunny = exp(-(0.8 * sunD + 1.1 * deep)) * (0.45 + 0.85 * lumps) + 0.20 * (1.0 - baseD);
                    float skyward = 0.90 + 0.14 * uvw.y + 0.45 * (lumps - 0.6);
                    vec3 matte = gasCol * (vec3(0.40, 0.43, 0.47) * skyward + vec3(0.62, 0.60, 0.56) * sunny) * dayLight;
                    litCol = mix(litCol, matte, large);
                }

                if (burning) {
                    litCol = mix(gasCol * vec3(0.75, 0.55, 0.35), vec3(1.0, 0.80, 0.42), smoothstep(0.35, 0.75, n)) * (0.55 + 0.75 * gFade);
                }

                // High optical extinction so tactical smoke genuinely blocks vision as solid cover!
                float stepAlpha = 1.0 - exp(-d * 1.48 * dt);
                accum += trans * litCol * stepAlpha;
                trans *= (1.0 - stepAlpha);
            }
            t += dt;
        }
        col = col * trans + accum;
        sceneShows *= trans;
    }

#ifdef HEAT
    fragColor = vec4(clamp(blastThermalHeat, 0.0, 1.0));
#else
    fragColor = vec4(col, sceneShows);
#endif
#endif
#ifndef SMOKE_PASS

    // 6. Sky / ambient blast flash overexposure
    float skyFlash = FlashAndBlur.x;
    // Open sky takes the full flash and surfaces take their share of it; only a camera near the open
    // is itself dazzled, so from deep cover the flash is just a bright hole and brighter walls.
    // Eyes adjusted to the dark see that hole flare harder.
    float flashVeil = skyFlash * (hasSceneHit ? camOutdoors * camOutdoors : 1.0 + 0.8 * (1.0 - camOutdoors));
    float flashOnSurface = hasSceneHit ? skyFlash * surfaceOutdoors : skyFlash;
    if (skyFlash > 0.005) {
        vec3 warmTint = vec3(1.0, 0.94, 0.82);
        vec3 empTint = vec3(0.68, 0.84, 1.0);
        vec3 flashTint = mix(warmTint, empTint, clamp(FlashAndBlur.w, 0.0, 1.0));
        col = relight(col, flashTint, max(0.0, flashOnSurface - flashVeil) * 1.5);
        col = col + flashTint * (flashVeil * 0.85);
        col = mix(col, flashTint, clamp(flashVeil * 0.45, 0.0, 0.72));
    }

    // The front itself reads as a thin dark line, even against a sky washed out by the flash
    col = min(col, vec3(1.15)) * (1.0 - clamp(shockLine, 0.0, 0.35));

    // 7. Retinal flash blindness: brief dazzling whiteout -> translucent photobleached glare so
    //    blazing plasma burns straight through the afterimage as vision recovers.
    float whiteout = FlashAndBlur.y;
    if (whiteout > 0.005) {
        vec3 white = vec3(1.0, 0.99, 0.96);
        vec3 afterimage = vec3(1.0, 0.88, 0.72);
        float opaqueDazzle = smoothstep(0.52, 0.92, whiteout);
        float glare = smoothstep(0.0, 0.68, whiteout) * 0.72;
        vec3 screened = 1.0 - (1.0 - clamp(col, 0.0, 1.0)) * (1.0 - afterimage * glare);
        col = mix(screened, white, opaqueDazzle);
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

    if (writeThermalAlpha) {
        // Blinding thermal sensor whiteout on prompt detonation flash & nuclear double-flash
        float thermalFlash = clamp(max(flashVeil, flashOnSurface) * 1.25 + whiteout * 1.60, 0.0, 1.0);
        blastThermalHeat = max(blastThermalHeat, thermalFlash);
    }

    col = col / (1.0 + max(vec3(0.0), col - 0.85) * 0.35);

    fragColor = vec4(clamp(col, 0.0, 1.0), writeThermalAlpha ? clamp(blastThermalHeat, 0.0, 1.0) : 1.0);
#endif
}
