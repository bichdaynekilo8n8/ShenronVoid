#version 150
uniform sampler2D DiffuseSampler;
uniform float Exposure;
uniform float Suppression;
uniform float Impact;
uniform float Distortion;
uniform float Phase;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 position = texCoord - 0.5;
    float edge = smoothstep(0.25, 0.69, length(position));
    float turbulence = sin(texCoord.y * 15.0 + Phase * 0.056) * cos(texCoord.x * 13.0 - Phase * 0.039);
    vec2 warp = position.yx * turbulence * (Exposure * 0.005 + edge * Suppression * 0.010) * Distortion;
    vec2 chroma = position * edge * Impact * 0.012 * Distortion;
    vec2 uv = clamp(texCoord + warp, 0.001, 0.999);
    vec4 sampled = texture(DiffuseSampler, uv);
    vec3 scene = sampled.rgb;
    if (Impact * Distortion > 0.005) {
        scene.r = texture(DiffuseSampler, clamp(uv + chroma, 0.001, 0.999)).r;
        scene.b = texture(DiffuseSampler, clamp(uv - chroma, 0.001, 0.999)).b;
    }
    vec3 dark = scene * vec3(0.45, 0.37, 0.57) + vec3(0.027, 0.012, 0.041);
    vec3 result = mix(scene, dark, Exposure);
    result *= 1.0 - 0.49 * edge * Suppression;
    result += vec3(0.16, 0.099, 0.048) * Impact * (0.15 + 0.85 * edge);
    fragColor = vec4(clamp(result, 0.0, 1.0), sampled.a);
}
