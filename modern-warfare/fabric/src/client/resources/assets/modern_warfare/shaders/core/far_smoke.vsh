#version 330
#extension GL_ARB_separate_shader_objects : require

// Smoke and lights far away. See FarSmoke.java

layout(std140) uniform Air {
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 Look;     // x = 1 if depth on the screen runs from 0 to 1
};

layout(location = 0) in vec3 Position; // in blocks from the eye
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec3 place;
layout(location = 1) out vec2 at;
layout(location = 2) out vec4 paint;

void main() {
    place = Position;
    at = UV0;
    paint = Color;
    gl_Position = ViewProj * vec4(place, 1.0);
    gl_Position.z = 0.5 * gl_Position.w; // land is asked for in the other shader
}
