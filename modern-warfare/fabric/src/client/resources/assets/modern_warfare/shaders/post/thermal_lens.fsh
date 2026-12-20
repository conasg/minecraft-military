#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform ThermalBlurParams {
    vec4 TexelStep; // xy = optical eyepiece PSF step in UV space
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// 9-tap optical eyepiece glass PSF & gentle bilinear upscale from lower-res phosphor tube
// to display resolution — removes crisp digital Minecraft pixel edges for an authentic goggle optic feel.
void main() {
    vec2 d = TexelStep.xy;
    vec3 col = texture(InSampler, texCoord).rgb * 0.28;
    col += texture(InSampler, clamp(texCoord + vec2( d.x,  0.0), 0.0, 1.0)).rgb * 0.11;
    col += texture(InSampler, clamp(texCoord + vec2(-d.x,  0.0), 0.0, 1.0)).rgb * 0.11;
    col += texture(InSampler, clamp(texCoord + vec2( 0.0,  d.y), 0.0, 1.0)).rgb * 0.11;
    col += texture(InSampler, clamp(texCoord + vec2( 0.0, -d.y), 0.0, 1.0)).rgb * 0.11;
    col += texture(InSampler, clamp(texCoord + vec2( d.x,  d.y), 0.0, 1.0)).rgb * 0.07;
    col += texture(InSampler, clamp(texCoord + vec2(-d.x,  d.y), 0.0, 1.0)).rgb * 0.07;
    col += texture(InSampler, clamp(texCoord + vec2(-d.x, -d.y), 0.0, 1.0)).rgb * 0.07;
    col += texture(InSampler, clamp(texCoord + vec2( d.x, -d.y), 0.0, 1.0)).rgb * 0.07;
    fragColor = vec4(col, 1.0);
}
