#version 150
uniform sampler2D DiffuseSampler;
uniform float Density;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 original = texture(DiffuseSampler, texCoord);
    float intensity = max(original.r, max(original.g, original.b));
    float violet = smoothstep(0.05, 0.33, min(original.r, original.b) - original.g);
    float glow = violet * smoothstep(0.28, 0.85, intensity);
    vec3 eclipse = original.rgb * vec3(0.27, 0.22, 0.34) + vec3(0.008, 0.004, 0.015);
    fragColor = vec4(mix(original.rgb, eclipse, Density * (1.0 - 0.8 * glow)), original.a);
}
