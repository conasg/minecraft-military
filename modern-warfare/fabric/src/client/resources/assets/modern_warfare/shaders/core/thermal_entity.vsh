#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform ThermalEntityParams {
    mat4 ViewProj;
};

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;

layout(location = 0) out vec4 vertexColor;

void main() {
    // Nudge 0.15% closer in camera-relative world space so every rendered entity surface passes
    // GEQUAL against its own scene depth without z-fighting while still failing behind any
    // grass blade, leaf, fence, or wall in front of the entity.
    gl_Position = ViewProj * vec4(Position * 0.9985, 1.0);
    vertexColor = Color;
}
