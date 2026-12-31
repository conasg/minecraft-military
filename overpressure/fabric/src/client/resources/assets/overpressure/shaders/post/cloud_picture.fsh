#version 330
#extension GL_ARB_separate_shader_objects : require

// Shows a small picture of a cloud where the cloud is. See CloudPictures.java

uniform sampler2D NowSampler;
uniform sampler2D OldSampler;
uniform sampler2D SolidDepthSampler;
uniform sampler2D FarSampler;
uniform sampler2D CleanSampler; // the scene before anything far away was drawn on it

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

layout(location = 0) in vec3 place;
layout(location = 0) out vec4 fragColor;

// As in blast.fsh
const float SKY = 8000.0;
const float COARSE = 900.0;

float distanceAt(vec2 uv) {
    float depth = textureLod(SolidDepthSampler, uv, 0.0).r;
    float dist = SKY;
    if (depth > 0.00001) {
        vec4 p = InvViewProj * vec4(uv * 2.0 - 1.0, Fade.y > 0.5 ? depth : depth * 2.0 - 1.0, 1.0);
        dist = length(p.xyz / p.w);
    }
    float far = textureLod(FarSampler, uv, 0.0).r;
    return far > 1.0 && dist > COARSE ? far : dist;
}

// What a picture shows in this direction: light, and in a how much of the scene is left
#ifdef HEAT
const vec4 NOTHING = vec4(0.0);
#else
const vec4 NOTHING = vec4(0.0, 0.0, 0.0, 1.0);
#endif

vec4 look(sampler2D picture, vec3 rd, vec3 middle, vec3 right, vec3 up) {
    vec3 ahead = cross(right, up);
    float along = dot(rd, ahead);
    if (abs(along) < 1e-6) return NOTHING;
    vec3 off = rd * (dot(middle, ahead) / along) - middle;
    vec2 at = vec2(dot(off, right) / dot(right, right), dot(off, up) / dot(up, up));
    float edge = max(abs(at.x), abs(at.y));
    if (edge >= 1.0) return NOTHING;
    // Glare may reach the edge of the picture, and must not end there in a straight line
    return mix(textureLod(picture, at * 0.5 + 0.5, 0.0), NOTHING, smoothstep(0.9, 1.0, edge));
}

// As in blast.fsh
float throughHaze(float dist) {
    return exp(-max(dist - 250.0, 0.0) / 1500.0);
}

void main() {
    vec2 screen = gl_FragCoord.xy / vec2(textureSize(SolidDepthSampler, 0));
    vec3 rd = normalize(place);
    // Where this line of sight passes the upright line through the middle of the cloud
    float level = dot(rd.xz, rd.xz);
    float reach = Cloud.w;
    float middle = length(Cloud.xyz);
    float t = clamp(dot(Cloud.xz, rd.xz) / max(level, 1e-4), middle - reach, middle + reach);
    float seen = smoothstep(t - reach * 0.55, t - reach * 0.10, distanceAt(screen));
    if (seen <= 0.0) discard;
    vec4 cloud = mix(look(OldSampler, rd, OldMiddle.xyz, OldRight.xyz, OldUp.xyz),
            look(NowSampler, rd, NowMiddle.xyz, NowRight.xyz, NowUp.xyz), Fade.x);
#ifdef HEAT
    fragColor = vec4(cloud.r * seen);
    return;
#endif
    float shows = mix(1.0, cloud.a, seen);
    // Haze before the cloud lets the scene show through, but that stands for the haze: things behind the cloud do not
    float clear = max(throughHaze(middle), 0.02);
    float haze = min((1.0 - clear) / clear * (1.0 - shows), shows);
    fragColor = vec4(cloud.rgb * seen + haze * textureLod(CleanSampler, screen, 0.0).rgb, shows - haze);
}
