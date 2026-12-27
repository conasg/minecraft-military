#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform FeedParams {
    mat4 ViewProj;
    vec4 Sky;      // rgb = sky colour, w = camera range in blocks
    vec4 Light;    // x = strength of sky light [0..1], y = darkest a surface can look, z = 1 for a thermal camera
    vec4 Eye;      // where the camera is now, from the same place as Position
};

layout(location = 0) in vec3 Position; // from where the feed began
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV2;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord;
layout(location = 2) out float dist;

float curve(float level) {
    return level / (4.0 - 3.0 * level);
}

void main() {
    gl_Position = ViewProj * vec4(Position, 1.0);
    vec2 lamp = clamp(vec2(UV2) / 240.0, 0.0, 1.0); // x = block light, y = sky light
    vec3 block = curve(lamp.x) * vec3(1.0, 0.88, 0.72);
    vec3 sky = curve(lamp.y) * Light.x * vec3(1.0);
    vertexColor = Color * vec4(clamp(max(block + sky, vec3(Light.y)), 0.0, 1.0), 1.0);
    texCoord = UV0;
    dist = length(Position - Eye.xyz);
}
