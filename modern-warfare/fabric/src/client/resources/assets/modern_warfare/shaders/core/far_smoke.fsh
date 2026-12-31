#version 330
#extension GL_ARB_separate_shader_objects : require

// Smoke and lights far away. See FarSmoke.java

uniform sampler2D SolidDepthSampler;
uniform sampler2D FarSampler;

layout(std140) uniform Air {
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 Look;     // x = 1 if depth on the screen runs from 0 to 1
};

layout(location = 0) in vec3 place;
layout(location = 1) in vec2 at;
layout(location = 2) in vec4 paint;
layout(location = 3) flat in vec4 lamp;
layout(location = 0) out vec4 fragColor;

// As in blast.fsh of Overpressure
const float SKY = 8000.0;
const float COARSE = 900.0;

float landAt(vec2 uv) {
    float depth = textureLod(SolidDepthSampler, uv, 0.0).r;
    float dist = SKY;
    if (depth > 0.00001) {
        vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, Look.x > 0.5 ? depth : depth * 2.0 - 1.0, 1.0);
        dist = length(p.xyz / p.w);
    }
    float far = textureLod(FarSampler, uv, 0.0).r;
    return far > 1.0 && dist > COARSE ? far : dist;
}

// Against the sky, things show through more haze than land does
float throughHaze(float dist) {
    return exp(-max(dist - 250.0, 0.0) / 3500.0);
}

float hash(vec2 p) {
    p = fract(p * vec2(0.1031, 0.1130));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x);
}

float noise(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = p - cell;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(cell), hash(cell + vec2(1.0, 0.0)), f.x), mix(hash(cell + vec2(0.0, 1.0)), hash(cell + 1.0), f.x), f.y);
}

void main() {
    float dist = length(place);
    vec2 dots = vec2(textureSize(SolidDepthSampler, 0));
#ifdef GLOW
    if (lamp.w > 0.5) {
        // The ground before it is nearer than the lamp, and must not hide the lower half of its glow. So only what is before
        // the lamp itself counts, and distant land is so coarse that it may stand a little too high.
        float nearest = lamp.z * 0.994 - 3.0;
        float shows = step(nearest, landAt(lamp.xy)) + step(nearest, landAt(lamp.xy + vec2(0.0, 1.5) / dots));
        if (shows < 0.5) discard;
    } else if (landAt(gl_FragCoord.xy / dots) < dist - 3.0) {
        discard; // what it shines from may stand right behind it
    }
    float r = dot(at, at);
    float core = exp(-r * 9.0);
    float halo = max(0.0, exp(-sqrt(r) * 3.6) - exp(-3.6)) * 0.5;
    fragColor = vec4((mix(paint.rgb, vec3(1.0), lamp.w > 0.5 ? 0.25 : 0.65) * core + paint.rgb * halo) * paint.a * sqrt(throughHaze(dist)), 1.0);
#else
    float land = landAt(gl_FragCoord.xy / dots);
    float shows = smoothstep(dist - 1.0, dist + 3.0, land);
    if (shows <= 0.0) discard;
    if (at.x < -5.0) { // a ball of smoke; the rest of the number tells one from another
        float seed = floor((-10.0 - at.x + 2.0) / 4.0);
        vec2 p = vec2(at.x + 10.0 + 4.0 * seed, at.y);
        float lumps = noise(p * 1.7 + seed * 5.3) * 0.6 + noise(p * 3.9 + seed * 2.1) * 0.4;
        float ball = 1.0 - smoothstep(0.30, 0.95, length(p) + (lumps - 0.5) * 0.75);
        ball *= 1.0 - smoothstep(0.8, 1.0, length(p));
        fragColor = vec4(paint.rgb * (0.72 + 0.56 * lumps), paint.a * ball * shows * throughHaze(dist));
        return;
    }
    // Billows, larger ones carrying smaller, and rough edges
    float billow = noise(at * vec2(0.9, 1.3)) * 0.65 + noise(at * vec2(2.3, 2.9) + 7.0) * 0.35;
    float edge = abs(at.y) + (billow - 0.5) * 0.7;
    float body = 1.0 - smoothstep(0.35, 1.0, edge);
    float fade = 1.0 - smoothstep(0.85, 1.0, abs(at.y)); // nothing may end at the edge of the ribbon itself
    fragColor = vec4(paint.rgb * (0.86 + 0.28 * billow), paint.a * body * fade * shows * throughHaze(dist));
#endif
}
