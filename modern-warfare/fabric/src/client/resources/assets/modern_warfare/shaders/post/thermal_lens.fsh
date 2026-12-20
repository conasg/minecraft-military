#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(std140) uniform ThermalBlurParams {
    vec4 TexelStep; // xy = texelSize * softnessRadius
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// Subtle 5-tap Germanium LWIR lens PSF softness (~0.9 px) over the already anti-aliased 1:1
// thermal output — gives an authentic slightly soft goggle optic feel with zero outline crawl!
void main() {
    vec2 d = TexelStep.xy;
    vec3 col = texture(InSampler, texCoord).rgb * 0.40;
    col += texture(InSampler, clamp(texCoord + vec2( d.x,  d.y), 0.0, 1.0)).rgb * 0.15;
    col += texture(InSampler, clamp(texCoord + vec2(-d.x,  d.y), 0.0, 1.0)).rgb * 0.15;
    col += texture(InSampler, clamp(texCoord + vec2(-d.x, -d.y), 0.0, 1.0)).rgb * 0.15;
    col += texture(InSampler, clamp(texCoord + vec2( d.x, -d.y), 0.0, 1.0)).rgb * 0.15;
    fragColor = vec4(col, 1.0);
}
