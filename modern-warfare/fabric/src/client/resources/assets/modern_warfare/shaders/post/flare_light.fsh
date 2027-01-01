#version 330
#extension GL_ARB_separate_shader_objects : require

// The light of flares in the sky, laid over the finished picture. Whatever the land's height map says stands between a place and
// a flare puts it in shadow, and the shadows move as the flare swings.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
// How high the land is around the eye: one dot for each column of blocks, at its place in the world modulo the size. See FlareLight.
uniform sampler2D HeightSampler;

layout(std140) uniform FlareParams {
    mat4 InvViewProj;
    vec4 Screen;     // xy = size, z = 1 if depth runs from 0 to 1, w = how many flares
    vec4 Eye;        // the eye's place modulo the map's size, its height, and how high the highest land is
    vec4 Rules;      // x = 1 if there is a map, y = how much daylight leaves of it
    vec4 Flares[8];  // for each: where it is from the eye + how far it shines, strength
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const vec3 HUE = vec3(1.0, 0.94, 0.80);
const int SIZE = 256;
const float KNOWN = 124.0; // blocks to each side of the eye
const float LOWEST = 1024.0;
const int COLUMNS = 72;

vec3 worldAt(vec2 uv, float depth) {
    float z = Screen.z > 0.5 ? depth : depth * 2.0 - 1.0;
    vec4 at = InvViewProj * vec4(uv * 2.0 - 1.0, z, 1.0);
    return at.xyz / max(abs(at.w), 1e-6);
}

float landAt(ivec2 column) {
    vec4 t = texelFetch(HeightSampler, column & (SIZE - 1), 0);
    return (t.r * 255.0 * 256.0 + t.g * 255.0) - LOWEST;
}

// From column to column toward the flare, until the line is above all land
bool lit(vec3 p, vec3 way) {
    if (Rules.x < 0.5 || max(abs(p.x), abs(p.z)) > KNOWN) {
        return true;
    }
    vec3 q = p + Eye.xyz;
    vec2 flat_ = abs(way.xz);
    ivec2 cell = ivec2(floor(q.xz));
    ivec2 go = ivec2(sign(way.xz));
    vec2 each = 1.0 / max(flat_, vec2(1e-5));
    vec2 next = mix(q.xz - vec2(cell), vec2(cell) + 1.0 - q.xz, greaterThan(way.xz, vec2(0.0))) * each;
    float from = 0.0;
    for (int i = 0; i < COLUMNS; i++) {
        // The line climbs, so it is lowest where it comes into the column
        float y = q.y + way.y * from;
        if (y > Eye.w) {
            return true;
        }
        if (landAt(cell) > y + 0.02) {
            return false;
        }
        if (next.x < next.y) {
            from = next.x;
            next.x += each.x;
            cell.x += go.x;
        } else {
            from = next.y;
            next.y += each.y;
            cell.y += go.y;
        }
    }
    return true;
}

void main() {
    vec3 col = texture(InSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    bool sky = depth < 0.00001;
    vec3 p = worldAt(texCoord, max(depth, 0.00001));
    float dist = sky ? 1e6 : length(p);
    vec3 rd = normalize(p);
    vec3 n = cross(dFdx(p), dFdy(p));
    n = length(n) > 1e-12 ? normalize(n) : -rd;
    n = dot(n, rd) > 0.0 ? -n : n;
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    float gets = 0.0;
    float halo = 0.0;
    vec3 off = p + n * (0.04 + 0.0025 * dist);
    for (int i = 0; i < int(Screen.w); i++) {
        vec3 at = Flares[i * 2].xyz;
        float reach = Flares[i * 2].w;
        float strength = Flares[i * 2 + 1].x;
        if (!sky) {
            vec3 to = at - p;
            float d = length(to);
            float share = max(0.0, 1.0 - d * d / (reach * reach));
            if (share > 0.0) {
                vec3 way = to / max(d, 0.001);
                float faces = dot(n, way);
                float falls = share * share * strength;
                // What the lit land throws back gets into the shadows a little, but not under a roof
                float open = Rules.x < 0.5 || max(abs(p.x), abs(p.z)) > KNOWN || landAt(ivec2(floor(off.xz + Eye.xz))) < off.y + Eye.y + 0.6 ? 1.0 : 0.0;
                float direct = faces > 0.0 && lit(off, way) ? 0.25 * smoothstep(0.0, 0.15, faces) + 0.75 * faces : 0.0;
                gets += falls * (direct + 0.07 * open);
            }
        }
        float away = length(at);
        if (dist > away - 1.0) {
            float side = dot(rd, at) > 0.0 ? length(cross(rd, at / max(away, 0.001))) : 2.0;
            halo += strength * (0.30 * exp(-side / 0.045) + 0.07 * exp(-side / 0.20)) / (1.0 + away * 0.0035);
        }
    }
    gets *= Rules.y;
    halo *= Rules.y;
    // The scene's own colour, lit up evenly, so that the ground keeps its pattern. What is bright already gains little
    float bright = dot(col, LUMA);
    vec3 shone = HUE * (mix(col, vec3(bright), 0.15) + 0.003) * gets * 2.9 / (0.12 + 9.0 * bright * bright);
    shone /= 1.0 + 0.8 * dot(shone, LUMA);
    col += shone;
    col += HUE * halo * (1.0 - 0.7 * bright);
    col += (jitter - 0.5) / 255.0;
    fragColor = vec4(col, 1.0);
}
