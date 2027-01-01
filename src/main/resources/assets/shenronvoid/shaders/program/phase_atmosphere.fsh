#version 150
uniform sampler2D DiffuseSampler;
uniform float Exposure;
uniform float Pulse;
uniform vec3 Tone;
uniform float Distortion;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 view = texCoord - 0.5;
    float edge = smoothstep(0.12, 0.72, length(view));
    float compression = sin(length(view) * 8.0 + Pulse * 1.7) * Pulse * Distortion;
    vec2 uv = clamp(texCoord + view * compression * (0.009 + 0.012 * edge), 0.001, 0.999);
    vec4 base = texture(DiffuseSampler, uv);
    vec3 low = base.rgb * (vec3(0.45, 0.38, 0.52) + Tone * 0.10) + Tone * 0.033;
    vec3 color = mix(base.rgb, low, Exposure * (0.70 + 0.30 * edge));
    color += Tone * Pulse * (0.038 + 0.08 * edge) * (1.0 - color);
    fragColor = vec4(clamp(color, 0.0, 1.0), base.a);
}
