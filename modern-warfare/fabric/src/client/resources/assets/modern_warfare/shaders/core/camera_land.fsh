#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(std140) uniform FeedParams {
    mat4 ViewProj;
    vec4 Sky;
    vec4 Light;
};

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord;
layout(location = 2) in float dist;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord) * vertexColor;
#ifdef ALPHA_CUTOUT
    if (color.a < ALPHA_CUTOUT) {
        discard;
    }
    color.a = 1.0;
#endif
    // The land ends at the camera's range, so fade into the sky instead of showing a cut edge.
    color.rgb = mix(color.rgb, Sky.rgb, smoothstep(0.80, 1.0, dist / Sky.w));
    fragColor = color;
}
