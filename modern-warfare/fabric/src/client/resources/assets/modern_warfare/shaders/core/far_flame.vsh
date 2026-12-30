#version 330
#extension GL_ARB_separate_shader_objects : require

// Aircraft and missiles far away. See FarFlightsRenderer.java

layout(std140) uniform Flight {
    mat4 Model;    // from its own space to blocks from the eye
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 Sun;      // xyz = the way to it, w = how bright the day is
    vec4 Look;     // x = how solid it is, y = 1 if depth on the screen runs from 0 to 1, z = size of its flame, w = how bright that is
    vec4 More;     // xyz = where its flame comes out, w = how much may stand before it, as that is the real one
};

layout(location = 0) out vec3 place;
layout(location = 1) out vec2 at;

void main() {
    int corner = gl_VertexIndex % 6;
    at = vec2(corner == 1 || corner == 2 || corner == 4 ? 1.0 : -1.0, corner == 2 || corner == 4 || corner == 5 ? 1.0 : -1.0);
    vec3 middle = (Model * vec4(More.xyz, 1.0)).xyz;
    vec3 ahead = normalize(middle);
    vec3 right = normalize(cross(ahead, abs(ahead.y) > 0.95 ? vec3(1.0, 0.0, 0.0) : vec3(0.0, 1.0, 0.0)));
    place = middle + (right * at.x + cross(right, ahead) * at.y) * Look.z * 3.0;
    gl_Position = ViewProj * vec4(place, 1.0);
    gl_Position.z = 0.5 * gl_Position.w;
}
