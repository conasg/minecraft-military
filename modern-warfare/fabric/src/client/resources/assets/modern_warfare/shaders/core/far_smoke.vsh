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
layout(location = 3) flat out vec4 lamp; // where a lamp on the ground is on the screen, how far away, and 1 if it is one

void main() {
    place = Position;
    at = UV0;
    lamp = vec4(0.0);
#ifdef GLOW
    if (abs(UV0.x) > 5.0) { // the rest of the number is how far the edge is from the middle
        at = sign(UV0);
        float half_size = abs(UV0.x) - 10.0;
        vec3 ahead = normalize(Position);
        vec3 right = normalize(cross(ahead, abs(ahead.y) > 0.95 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0)));
        vec3 middle = Position - half_size * (right * at.x + cross(right, ahead) * at.y);
        vec4 seen = ViewProj * vec4(middle, 1.0);
        lamp = vec4(seen.xy / seen.w * 0.5 + 0.5, length(middle), 1.0);
    }
#endif
    paint = Color;
    gl_Position = ViewProj * vec4(place, 1.0);
    gl_Position.z = 0.5 * gl_Position.w; // land is asked for in the other shader
}
