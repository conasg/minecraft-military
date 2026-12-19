#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform ThermalBlurParams {
    vec4 TexelStep; // xy = direction * texelSize * radiusScale
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// Bilinear-optimized 9-tap separable Gaussian blur (5 hardware-filtered taps) for hot IR bloom
void main() {
    vec2 stepUv = TexelStep.xy;
    float acc = texture(InSampler, texCoord).r * 0.22702703;
    acc += texture(InSampler, clamp(texCoord + stepUv * 1.38461538, 0.0, 1.0)).r * 0.31621622;
    acc += texture(InSampler, clamp(texCoord - stepUv * 1.38461538, 0.0, 1.0)).r * 0.31621622;
    acc += texture(InSampler, clamp(texCoord + stepUv * 3.23076923, 0.0, 1.0)).r * 0.07027027;
    acc += texture(InSampler, clamp(texCoord - stepUv * 3.23076923, 0.0, 1.0)).r * 0.07027027;
    fragColor = vec4(acc, 0.0, 0.0, 1.0);
}
