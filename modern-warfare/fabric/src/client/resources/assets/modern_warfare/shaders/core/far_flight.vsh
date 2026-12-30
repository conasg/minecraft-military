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

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec3 Normal;

layout(location = 0) out vec3 place;
layout(location = 1) out vec4 paint;

void main() {
    place = (Model * vec4(Position, 1.0)).xyz;
    vec3 n = normalize(mat3(Model) * Normal);
    float day = mix(0.16, 1.0, clamp((Sun.w - 0.24) / 0.76, 0.0, 1.0));
    float light = 0.72 + 0.08 * n.y + 0.30 * max(dot(n, Sun.xyz), 0.0);
    paint = vec4(Color.rgb * light * day, Look.x);
    gl_Position = ViewProj * vec4(place, 1.0);
    // A depth of its own, nearer is greater, as the game's ends before such distances
    float w = gl_Position.w;
    gl_Position.z = Look.y > 0.5 ? 20.0 : 40.0 - w;
}
