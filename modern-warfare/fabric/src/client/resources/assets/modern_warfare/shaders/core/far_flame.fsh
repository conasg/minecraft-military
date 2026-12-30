#version 330
#extension GL_ARB_separate_shader_objects : require

// Aircraft and missiles far away. See FarFlightsRenderer.java

uniform sampler2D SolidDepthSampler;
uniform sampler2D FarSampler;

layout(std140) uniform Flight {
    mat4 Model;    // from its own space to blocks from the eye
    mat4 ViewProj;
    mat4 InvViewProj;
    vec4 Sun;      // xyz = the way to it, w = how bright the day is
    vec4 Look;     // x = how solid it is, y = 1 if depth on the screen runs from 0 to 1, z = size of its flame, w = how bright that is
    vec4 More;     // xyz = where its flame comes out, w = how much may stand before it, as that is the real one
};

layout(location = 0) in vec3 place;
layout(location = 1) in vec2 at;
layout(location = 0) out vec4 fragColor;

// As in blast.fsh of Overpressure
const float SKY = 8000.0;
const float COARSE = 900.0;

float landAt(vec2 uv) {
    float depth = textureLod(SolidDepthSampler, uv, 0.0).r;
    float dist = SKY;
    if (depth > 0.00001) {
        vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, Look.y > 0.5 ? depth : depth * 2.0 - 1.0, 1.0);
        dist = length(p.xyz / p.w);
    }
    float far = textureLod(FarSampler, uv, 0.0).r;
    return far > 1.0 && dist > COARSE ? far : dist;
}

// Against the sky, things show through more haze than land does
float throughHaze(float dist) {
    return exp(-max(dist - 250.0, 0.0) / 3500.0);
}

void main() {
    float dist = length(place);
    if (landAt(gl_FragCoord.xy / vec2(textureSize(SolidDepthSampler, 0))) < dist - More.w) discard;
    float r = length(at) * 3.0;
    float core = exp(-r * r * 1.6);
    float halo = max(0.0, exp(-r * 1.9) - exp(-5.7)) * 0.45;
    fragColor = vec4((vec3(1.0, 0.92, 0.78) * core + vec3(1.0, 0.55, 0.20) * halo) * Look.w * sqrt(throughHaze(dist)), 1.0);
}
