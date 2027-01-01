#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform mat4 ClipToCamera;
uniform vec4 FieldA;
uniform vec4 FieldB;
uniform vec2 Height;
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

void main() {
    vec4 original = texture(DiffuseSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;
    float darkness;
    if (depth < 0.999999) {
        vec3 point = vec3(0.0);
        vec4 position = ClipToCamera * vec4(texCoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
        if (abs(position.w) > 0.000001) point = position.xyz / position.w;
        float field = max(density(point, FieldA), density(point, FieldB));
        float protection = max(sanctuary(point, FieldA, Height.x), sanctuary(point, FieldB, Height.y));
        darkness = field * (1.0 - protection);
    } else {
        float skyA = FieldA.w * (1.0 - smoothstep(64.0, 128.0, length(FieldA.xyz)));
        float skyB = FieldB.w * (1.0 - smoothstep(64.0, 128.0, length(FieldB.xyz)));
        darkness = max(skyA, skyB);
    }
    // Preserve the colour of the scene and a small floor for already dim terrain.
    vec3 eclipse = original.rgb * vec3(0.17, 0.13, 0.21) + vec3(0.007, 0.004, 0.013);
    fragColor = vec4(mix(original.rgb, eclipse, darkness), original.a);
}
