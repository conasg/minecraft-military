#version 330
#extension GL_ARB_separate_shader_objects : require

// A camera picture after an analogue radio link. Colour goes first, then the lines tear, then snow wins.

uniform sampler2D InSampler;

layout(std140) uniform LinkParams {
    vec2 Size;
    float Time;
    float Signal;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float hash11(float x) {
    return fract(sin(x * 78.233) * 43758.5453);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 345.45));
    p += dot(p, p + 34.345);
    return fract(p.x * p.y);
}

void main() {
    float lost = 1.0 - clamp(Signal, 0.0, 1.0);
    vec2 uv = texCoord;

    // Bands of lines slip sideways now and then.
    float beat = floor(Time * 9.0);
    float band = floor(uv.y * mix(14.0, 34.0, lost));
    float slip = step(1.0 - lost * lost * 0.55, hash21(vec2(band, beat)));
    uv.x += slip * (hash21(vec2(band + 7.0, beat)) - 0.5) * 0.30 * lost;
    // The whole picture rolls when the signal is nearly gone.
    float roll = step(1.0 - max(0.0, lost - 0.55) * 0.5, hash11(floor(Time * 2.5)));
    uv.y = fract(uv.y + roll * hash11(floor(Time * 14.0)) * 0.25);
    uv.x = clamp(uv.x, 0.0, 1.0);

    float lines = mix(270.0, 110.0, lost * lost);
    vec2 grid = vec2(lines * Size.x / max(Size.y, 1.0), lines);
    vec2 cell = floor(uv * grid);
    vec2 at = (cell + 0.5) / grid;
    vec3 col = texture(InSampler, at).rgb;
    // Colour smears a little to the side even on a good link.
    vec3 beside = texture(InSampler, at - vec2(2.0 / grid.x, 0.0)).rgb;
    float lum = dot(col, vec3(0.299, 0.587, 0.114));
    vec3 tint = mix(col - lum, beside - dot(beside, vec3(0.299, 0.587, 0.114)), 0.6);
    col = lum + tint * mix(0.85, 0.0, smoothstep(0.35, 0.75, lost));

    float frame = floor(Time * 24.0);
    float grain = hash21(vec2(hash21(cell), hash11(frame))) - 0.5;
    col += grain * mix(0.05, 0.75, lost * lost);
    float snow = step(1.0 - lost * lost * 0.35, hash21(cell * 0.5 + hash11(frame + 3.0) * 97.0));
    col = mix(col, vec3(0.85), snow * 0.8);
    col *= 0.95 + 0.05 * sin(texCoord.y * lines * 6.2831853);
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
