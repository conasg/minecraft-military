#version 330
#extension GL_ARB_separate_shader_objects : require

// The board that a small picture of a cloud stands on. See CloudPictures.java

layout(std140) uniform Board {
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 Cloud;     // xyz = its middle seen from the eye, w = its radius
    vec4 NowMiddle; // the board of the newest picture, and half its width to the right and up
    vec4 NowRight;
    vec4 NowUp;
    vec4 OldMiddle; // and of the one before
    vec4 OldRight;
    vec4 OldUp;
    vec4 Fade;      // x = how far the newest has faded in, y = 1 if depth on the screen runs from 0 to 1
};

layout(location = 0) out vec3 place;

void main() {
    int corner = gl_VertexIndex % 6;
    vec2 at = vec2(corner == 1 || corner == 2 || corner == 4 ? 1.0 : -1.0, corner == 2 || corner == 4 || corner == 5 ? 1.0 : -1.0);
    place = NowMiddle.xyz + NowRight.xyz * at.x + NowUp.xyz * at.y;
    gl_Position = ViewProj * vec4(place, 1.0);
    // Farther than the farthest thing the game draws would be cut off. Land hides it in the other shader.
    gl_Position.z = 0.5 * gl_Position.w;
}
