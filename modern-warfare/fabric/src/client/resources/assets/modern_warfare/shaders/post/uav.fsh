#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform UavParams {
    vec2 InSize;
    float UAVTime;
    float UAVSignal;
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

const vec3  LUMA = vec3(0.2126, 0.7152, 0.0722);
const float FEED_LINES = 240.0;
const float BRIGHTNESS = 0.92;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 345.45));
    p += dot(p, p + 34.345);
    return fract(p.x * p.y);
}

float hash11(float x) {
    return fract(sin(x * 78.233) * 43758.5453);
}

void main() {
    float signal = clamp(UAVSignal, 0.0, 1.0);
    float degrade = 1.0 - signal;
    vec2 uv = texCoord;

    // Transient blocky datamosh glitches
    float glitchClock = floor(UAVTime * 6.0);
    float glitchChance = mix(0.02, 0.6, degrade);
    if (hash11(glitchClock) > 1.0 - glitchChance) {
        vec2 cell = floor(uv * vec2(8.0, 6.0));
        if (hash21(cell + glitchClock) > 0.6) {
            vec2 jump = (vec2(hash21(cell + 1.3), hash21(cell + 2.7)) - 0.5) * mix(0.06, 0.28, degrade);
            uv = clamp(uv + jump, 0.0, 1.0);
        }
    }

    // Downscale onto a fixed analog line count
    float lines = mix(FEED_LINES, FEED_LINES * 0.35, degrade * degrade);
    vec2 feedSize = vec2(lines * (InSize.x / max(InSize.y, 1.0)), lines);
    vec2 feedTexel = 1.0 / feedSize;
    vec2 fuv = (floor(uv * feedSize) + 0.5) * feedTexel;

    // Soft 2x2 tap + monochrome image-intensifier curve
    vec3 scene = 0.25 * (
          texture(InSampler, fuv + feedTexel * vec2(-0.25, -0.25)).rgb
        + texture(InSampler, fuv + feedTexel * vec2( 0.25, -0.25)).rgb
        + texture(InSampler, fuv + feedTexel * vec2(-0.25,  0.25)).rgb
        + texture(InSampler, fuv + feedTexel * vec2( 0.25,  0.25)).rgb);
    float lum = dot(scene, LUMA);
    float gained = 1.0 - exp(-lum * 2.8);
    float img = clamp(mix(lum, gained, 0.72), 0.0, 1.0);

    // Coarse stationary boiling sensor grain
    float grainLines = mix(150.0, 64.0, degrade);
    vec2 gcell = floor(uv * vec2(grainLines * (InSize.x / max(InSize.y, 1.0)), grainLines));
    float gframe = hash11(floor(UAVTime * 24.0));
    float grain = hash21(vec2(hash21(gcell), gframe)) - 0.5;
    img += grain * mix(0.05, 0.85, degrade);

    // Contrast collapse & soft vignette
    float contrast = mix(1.0, 2.6, degrade);
    img = clamp((img - 0.5) * contrast + 0.5, 0.0, 1.0);
    img *= BRIGHTNESS;
    float vig = 1.0 - smoothstep(0.55, 0.95, length(uv - 0.5));
    img *= mix(0.80, 1.0, vig);

    img = clamp(img, 0.0, 1.0);
    fragColor = vec4(vec3(img) * vec3(0.96, 0.98, 1.0), 1.0);
}
