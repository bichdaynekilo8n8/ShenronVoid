#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float GameTime;
in vec2 texCoord;
in vec4 tint;
in vec3 worldDir;
out vec4 fragColor;
void main() {
    vec3 dir = normalize(worldDir);
    float flow = sin(dir.x * 17.0 + dir.y * 23.0 + GameTime * 1884.9556);
    vec2 offset = vec2(flow, sin(dir.z * 31.0 - GameTime * 1256.6371)) * 0.006;
    vec4 surface = texture(Sampler0, texCoord + offset);
    if (surface.a < 0.004) discard;
    vec3 energy = surface.rgb * (0.94 + 0.06 * flow);
    fragColor = vec4(energy, surface.a) * tint * ColorModulator;
}
