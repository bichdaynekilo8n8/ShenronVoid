#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform mat4 ClipToCamera;
uniform vec4 FieldA;
uniform vec4 FieldB;
uniform vec2 Height;
uniform vec2 PortalGlow;
in vec2 texCoord;
out vec4 fragColor;

float density(vec3 point, vec4 field) {
    float distanceToRift = length(point - field.xyz);
    return field.w * smoothstep(8.0, 24.0, distanceToRift)
        * (1.0 - smoothstep(64.0, 128.0, distanceToRift));
}

float sanctuary(vec3 point, vec4 field, float height) {
    vec3 delta = point - field.xyz;
    delta.y -= clamp(delta.y, 0.0, height);
    return field.w * (1.0 - smoothstep(0.5, 3.4, length(delta)));
}

float radiance(vec3 point, vec4 field, float height, float gain) {
    vec3 delta = point - field.xyz;
    delta.y -= clamp(delta.y, height * .11, height * .83);
    float distanceToSurface = length(delta);
    float range = min(15.0, 5.5 + height * .68);
    float falloff = 1.0 - smoothstep(1.6, range, distanceToSurface);
    return gain * falloff * falloff;
}

void main() {
    vec4 original = texture(DiffuseSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;
    float darkness;
    float light = 0.0;
    if (depth < 0.999999) {
        vec3 point = vec3(0.0);
        vec4 position = ClipToCamera * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        if (abs(position.w) > 0.000001) point = position.xyz / position.w;
        float field = max(density(point, FieldA), density(point, FieldB));
        float protection = max(sanctuary(point, FieldA, Height.x), sanctuary(point, FieldB, Height.y));
        darkness = field * (1.0 - protection);
        light = max(radiance(point, FieldA, Height.x, PortalGlow.x),
            radiance(point, FieldB, Height.y, PortalGlow.y));
    } else {
        float skyA = FieldA.w * (1.0 - smoothstep(64.0, 128.0, length(FieldA.xyz)));
        float skyB = FieldB.w * (1.0 - smoothstep(64.0, 128.0, length(FieldB.xyz)));
        darkness = max(skyA, skyB);
    }
    float luma = dot(original.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 eclipse = mix(original.rgb, vec3(luma), 0.44 * darkness) * vec3(0.17, 0.13, 0.21)
        + vec3(0.007, 0.004, 0.013);
    vec3 dimmed = mix(original.rgb, eclipse, darkness);
    vec3 violet = vec3(.42, .17, .69);
    vec3 lit = dimmed + violet * light * (0.21 + 0.51 * sqrt(max(original.rgb, vec3(0.0))));
    fragColor = vec4(min(lit, vec3(1.0)), original.a);
}
