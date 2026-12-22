#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D CloudSampler;

layout(std140) uniform SkyParams {
    mat4 InvViewProj;
    vec4 Zenith;     // rgb, w = 1 when clip space depth runs 0..1
    vec4 Horizon;    // rgb, w = cloud cover [0..1]
    vec4 Sun;        // xyz = direction, w = strength
    vec4 Clouds;     // xy = camera position over the cloud map in texels, z = cloud height above the camera, w = brightness
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 ndc = texCoord * 2.0 - 1.0;
    vec4 far = InvViewProj * vec4(ndc, 0.02, 1.0);
    vec4 near = InvViewProj * vec4(ndc, 0.8, 1.0);
    vec3 ray = normalize(far.xyz / far.w - near.xyz / near.w);

    vec3 color = mix(Horizon.rgb, Zenith.rgb, pow(clamp(ray.y, 0.0, 1.0), 0.45));
    float toSun = max(dot(ray, normalize(Sun.xyz)), 0.0);
    color += vec3(1.0, 0.92, 0.75) * Sun.w * (smoothstep(0.9988, 0.9994, toSun) + 0.25 * pow(toSun, 90.0));

    // Flat clouds, seen from either side.
    float t = Clouds.z / ray.y;
    if (t > 0.0 && t < 900.0) {
        vec2 at = (Clouds.xy + ray.xz * t / 12.0) / 256.0;
        float cover = texture(CloudSampler, at).a > 0.5 ? 1.0 : 0.0;
        color = mix(color, vec3(Clouds.w), cover * Horizon.w * 0.8 * (1.0 - smoothstep(350.0, 900.0, t)));
    }
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
