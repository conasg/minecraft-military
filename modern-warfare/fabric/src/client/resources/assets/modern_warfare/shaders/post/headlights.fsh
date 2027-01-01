#version 330
#extension GL_ARB_separate_shader_objects : require

// Vehicles' head lamps and the torches on guns, laid over the finished picture: what they light, the haze in their beams, and their glare.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
// How far each beam gets before it meets a block: one strip for each vehicle. See Headlights.
uniform sampler2D ReachSampler;

layout(std140) uniform HeadlightParams {
    mat4 InvViewProj;
    vec4 Screen;       // xy = size, z = 1 if depth runs from 0 to 1, w = how many vehicles
    vec4 Beams[28];    // for each vehicle: lamp + strip, lamp + strength, forward + how many times farther than a car's
                       // it shines, up + 1 for a torch, where its strip was made from,
                       // and forward and up then
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const vec3 WARM = vec3(1.0, 0.93, 0.80);
const vec3 WHITE = vec3(1.0, 0.97, 0.90);
const vec2 STRIP = vec2(64.0, 32.0);
const float STRIPS = 8.0;
const vec2 WIDE = vec2(0.85, 0.45); // radians to each side, and up and down
const float RANGE = 48.0;
const int HAZE_STEPS = 10;

vec3 worldAt(vec2 uv, float depth) {
    float z = Screen.z > 0.5 ? depth : depth * 2.0 - 1.0;
    vec4 at = InvViewProj * vec4(uv * 2.0 - 1.0, z, 1.0);
    return at.xyz / max(abs(at.w), 1e-6);
}

float reach(ivec2 cell, float strip, float strong) {
    cell = clamp(cell, ivec2(0), ivec2(STRIP) - 1);
    vec4 t = texelFetch(ReachSampler, cell + ivec2(0, int(strip * STRIP.y)), 0);
    return (t.r * 255.0 * 256.0 + t.g * 255.0) / 65535.0 * 64.0 * strong;
}

// 1 where the lamps can see it. Rays skim the ground, so the farthest of four neighbours counts, or it would be striped.
float seen(vec3 p, int v) {
    vec3 d = p - Beams[v + 4].xyz;
    vec3 f = Beams[v + 5].xyz;
    vec3 u = Beams[v + 6].xyz;
    vec3 l = cross(u, f);
    float dist = length(d);
    vec3 q = vec3(dot(d, l), dot(d, u), dot(d, f));
    vec2 angle = vec2(atan(q.x, q.z), asin(clamp(q.y / max(dist, 0.001), -1.0, 1.0)));
    vec2 at = (angle / WIDE * 0.5 + 0.5) * STRIP - 0.5;
    ivec2 c = ivec2(floor(at));
    vec2 k = at - vec2(c);
    float strip = Beams[v].w;
    float need = dist - 0.7 - dist * 0.03;
    float r[9];
    for (int i = 0; i < 9; i++) {
        r[i] = reach(c + ivec2(i % 3, i / 3) - ivec2(k.x < 0.5 ? 1 : 0, k.y < 0.5 ? 1 : 0), strip, Beams[v + 2].w);
    }
    vec2 w = vec2(k.x < 0.5 ? k.x + 0.5 : k.x - 0.5, k.y < 0.5 ? k.y + 0.5 : k.y - 0.5);
    float a = step(need, max(max(r[0], r[1]), max(r[3], r[4])));
    float b = step(need, max(max(r[1], r[2]), max(r[4], r[5])));
    float e = step(need, max(max(r[3], r[4]), max(r[6], r[7])));
    float g = step(need, max(max(r[4], r[5]), max(r[7], r[8])));
    return mix(mix(a, b, w.x), mix(e, g, w.x), w.y);
}

// A bright patch on the road ahead, a soft spread to both sides, and little above the lamps
float beam(vec3 way, vec3 f, vec3 u, bool torch) {
    vec3 l = cross(u, f);
    float ahead = dot(way, f);
    if (ahead < 0.15) {
        return 0.0;
    }
    if (torch) { // round, with a bright middle and a faint spill
        float off = acos(min(ahead, 1.0));
        return 0.9 * exp(-off * off / 0.018) + 0.13 * exp(-off * off / 0.13);
    }
    float yaw = atan(dot(way, l), ahead);
    float pitch = asin(clamp(dot(way, u), -1.0, 1.0)) + 0.035;
    float up = pitch > 0.0 ? 0.085 : 0.16;
    float spot = exp(-yaw * yaw / 0.050 - pitch * pitch / (up * up));
    float wide = exp(-yaw * yaw / 0.26 - pitch * pitch / (pitch > 0.0 ? 0.022 : 0.10));
    return spot + 0.30 * wide;
}

float fades(float d, float strong) {
    d /= strong;
    return 1.0 / (1.0 + d * d / 210.0) * smoothstep(RANGE, RANGE * 0.6, d);
}

void main() {
    vec3 col = texture(InSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    bool sky = depth < 0.00001;
    vec3 p = worldAt(texCoord, max(depth, 0.00001));
    float dist = sky ? 1000.0 : length(p);
    vec3 rd = normalize(p);
    vec3 n = cross(dFdx(p), dFdy(p));
    n = length(n) > 1e-9 ? normalize(n) : -rd;
    n = dot(n, rd) > 0.0 ? -n : n;
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));

    vec3 lit = vec3(0.0);
    float torches = 0.0;
    vec3 haze = vec3(0.0);
    vec3 glare = vec3(0.0);
    for (int i = 0; i < int(Screen.w); i++) {
        int v = i * 7;
        vec3 f = Beams[v + 2].xyz;
        vec3 u = Beams[v + 3].xyz;
        float strength = Beams[v + 1].w;
        float strong = Beams[v + 2].w;
        bool torch = Beams[v + 3].w > 0.5;
        vec3 hue = torch ? WHITE : WARM;
        vec3 middle = (Beams[v].xyz + Beams[v + 1].xyz) * 0.5;
        if (!sky && dot(p - middle, f) > 0.0 && length(p - middle) < RANGE * strong) {
            float both = 0.0;
            for (int k = 0; k < 2; k++) {
                vec3 to = p - Beams[v + k].xyz;
                float d = length(to);
                vec3 way = to / max(d, 0.001);
                // The road is lit at a very flat angle, and would stay black if that counted in full
                float faces = max(dot(n, -way), 0.0);
                both += beam(way, f, u, torch) * fades(d, strong) * (faces > 0.0 ? 0.35 + 0.65 * faces : 0.0);
            }
            if (both > 0.002) {
                // A little off the surface, or the road would shade itself where the rays are far apart
                float gets = both * seen(p + n * (0.1 + 0.032 * length(p - middle)), v) * strength * strong;
                if (torch) {
                    torches += gets;
                } else {
                    lit += WARM * gets;
                }
            }
        }
        // Haze: a few steps through the stretch of this pixel's line that is near the beam
        float along = clamp(dot(middle + f * 9.0, rd), 0.0, 1000.0);
        float from = max(0.0, along - 16.0);
        float to = min(dist, along + 16.0);
        if (to > from && length(rd * along - middle - f * 9.0) < 22.0) {
            float step_ = (to - from) / float(HAZE_STEPS);
            float sum = 0.0;
            for (int s = 0; s < HAZE_STEPS; s++) {
                vec3 q = rd * (from + (float(s) + jitter) * step_);
                float d = length(q - middle);
                float b = beam((q - middle) / max(d, 0.001), f, u, torch);
                if (b > 0.02) {
                    sum += b * fades(d, strong) * smoothstep(0.0, 1.5, d) * seen(q, v);
                }
            }
            haze += hue * sum * step_ * strength * (torch ? 0.0022 : 0.0065);
        }
        for (int k = 0; k < 2; k++) {
            vec3 lamp = Beams[v + k].xyz + f * 0.05;
            float away = length(lamp);
            float facing = max(dot(-lamp / max(away, 0.001), f), 0.0);
            if (dist > away - 0.25 && facing > 0.0) {
                float off = length(cross(rd, lamp / max(away, 0.001)));
                off = dot(rd, lamp) > 0.0 ? off : 2.0;
                float size = 0.010 + 0.10 / (1.0 + away * 0.6);
                glare += hue * strength * (pow(facing, 6.0) * (exp(-off * off / (size * size)) + 0.16 * exp(-off / 0.07)));
            }
        }
    }
    float bright = dot(col, LUMA);
    // The scene's own colour, lit up. What the sun has already lit gains little
    // A torch is for caves, where hardly any colour is left to light up, and at night what is left is off. Near it nothing may turn into one flat glare
    vec3 shone = WHITE * (mix(col, vec3(bright), 0.4) + 0.010) * (torches * 3.0 / (bright + 0.055)) / (1.0 + bright * 5.0);
    shone /= 1.0 + 1.1 * max(shone.r, max(shone.g, shone.b));
    col += col * (lit * 2.6 / (bright + 0.10)) / (1.0 + bright * 5.0);
    col += shone;
    col += (haze + glare) * (1.0 - 0.6 * bright);
    col += (jitter - 0.5) / 255.0;
    fragColor = vec4(col, 1.0);
}
