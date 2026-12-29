#version 150
uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Strength;
uniform float Phase;
uniform float Impact;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 p = 2.0 * texCoord - 1.0;
    float edge = smoothstep(0.61, 1.0, max(abs(p.x), abs(p.y)));
    float k = edge * edge * Strength;
    vec2 texel = 1.0 / max(OutSize, vec2(1.0));
    float bend = sin(p.y * 17.0 + 3.0 * Phase) * cos(p.x * 9.0 - 2.0 * Phase);
    vec2 uv = texCoord + k * texel * (vec2(-p.y, p.x) * bend * 1.7 - p * 1.3);
    vec2 tear = texel * p * k * 0.72;
    vec2 margin = texel * .5 + abs(tear);
    uv = clamp(uv, margin, 1.0 - margin);
    vec4 scene = texture(DiffuseSampler, uv);
    scene.r = texture(DiffuseSampler, uv - tear).r;
    scene.b = texture(DiffuseSampler, uv + tear).b;
    if (Impact > .005) {
        // Retain a sharp center and a readable silhouette at the periphery.
        vec2 tap = texel * (1.0 + 2.0 * Impact) * (0.3 + 0.7 * edge);
        vec3 blur = texture(DiffuseSampler, uv + tap).rgb + texture(DiffuseSampler, uv - tap).rgb
                + texture(DiffuseSampler, uv + tap * vec2(1,-1)).rgb
                + texture(DiffuseSampler, uv + tap * vec2(-1,1)).rgb;
        scene.rgb = mix(scene.rgb, .25 * blur, Impact * (.16 + .44 * edge));
    }
    fragColor = scene;
}
