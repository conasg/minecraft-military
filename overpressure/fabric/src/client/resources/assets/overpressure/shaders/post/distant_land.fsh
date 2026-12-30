#version 330
#extension GL_ARB_separate_shader_objects : require

// Turns the depth of land drawn by Voxy into the game's own. See DistantLand.java

uniform sampler2D FarDepthSampler;

layout(std140) uniform FarParams {
    mat4 ToGame;
    mat4 ToBlocks;
    vec4 Flags; // x = 1 if depth on the screen runs from 0 to 1, 0 if from -1 to 1
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    float far = textureLod(FarDepthSampler, texCoord, 0.0).r;
    // Nothing there, or land that the game draws itself
    if (far <= 0.0 || far >= 1.0) {
        discard;
    }
    bool zeroToOne = Flags.x > 0.5;
    vec4 place = vec4(texCoord * 2.0 - 1.0, zeroToOne ? far : far * 2.0 - 1.0, 1.0);
    vec4 p = ToGame * place;
    float z = p.z / p.w;
    // Land beyond the farthest thing the game can draw is still land and not sky. A little nearer than it is, as
    // Voxy may have put it into the game's depth already.
    gl_FragDepth = clamp((zeroToOne ? z : z * 0.5 + 0.5) * 1.001, 0.000011, 1.0);
    // The game's depth is too coarse for thousands of blocks
    vec4 q = ToBlocks * place;
    fragColor = vec4(length(q.xyz / q.w));
}
