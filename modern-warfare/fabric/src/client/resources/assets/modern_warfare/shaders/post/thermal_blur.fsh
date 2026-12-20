#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform ThermalBlurParams {
    vec4 TexelStep; // xy = direction * texelSize * radiusScale
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// Bilinear-optimized 9-tap separable Gaussian blur (5 hardware-filtered taps) over all 3 channels:
//   R = smoothed thermal field (for smooth ENVG-B orange thermal edge detection)
//   G = I2 night-vision optical bloom & daytime overexposure glare
//   B = fiery thermal halation (fire, lava, explosions, mushroom clouds)
void main() {
    vec2 stepUv = TexelStep.xy;
    vec3 acc = texture(InSampler, texCoord).rgb * 0.22702703;
    acc += texture(InSampler, clamp(texCoord + stepUv * 1.38461538, 0.0, 1.0)).rgb * 0.31621622;
    acc += texture(InSampler, clamp(texCoord - stepUv * 1.38461538, 0.0, 1.0)).rgb * 0.31621622;
    acc += texture(InSampler, clamp(texCoord + stepUv * 3.23076923, 0.0, 1.0)).rgb * 0.07027027;
    acc += texture(InSampler, clamp(texCoord - stepUv * 3.23076923, 0.0, 1.0)).rgb * 0.07027027;
    fragColor = vec4(acc, 1.0);
}
