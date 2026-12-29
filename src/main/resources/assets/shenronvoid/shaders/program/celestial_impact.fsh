#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float CenterX, CenterY, PlanetX, PlanetY, PlanetRadius;
uniform float AgeMs, Strength, Flash;
in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 color) { return dot(color, vec3(0.2126, 0.7152, 0.0722)); }
float hash(float n) { return fract(sin(n * 127.1 + 311.7) * 43758.5453); }

void main() {
    vec4 original = texture(DiffuseSampler, texCoord);
    float aspect = InSize.x / InSize.y;
    vec2 scale = vec2(aspect, 1.0);
    // Deliberately stepped ink edges, matching Minecraft's block/pixel aesthetic.
    vec2 uv = (floor(texCoord * InSize / 2.0) * 2.0 + 1.0) / InSize;
    vec2 d = (uv - vec2(CenterX, CenterY)) * scale;
    float r = length(d);
    float pixel = 2.0 / InSize.y;
    float ink = smoothstep(0.22, 0.76, luma(original.rgb));
    vec2 tap = 2.0 / InSize;
    float edge = abs(luma(texture(DiffuseSampler, uv + vec2(tap.x, 0)).rgb)
                   - luma(texture(DiffuseSampler, uv - vec2(tap.x, 0)).rgb))
               + abs(luma(texture(DiffuseSampler, uv + vec2(0, tap.y)).rgb)
                   - luma(texture(DiffuseSampler, uv - vec2(0, tap.y)).rgb));
    // Bound highlights: no full-white flash, no oscillation or repeated polarity changes.
    vec3 cinematic = vec3(clamp(ink * 0.78 + edge * 0.8, 0.025, 0.9));
    float silhouette = 1.0 - smoothstep(60.0, 160.0, AgeMs);
    float sphere = length((uv - vec2(PlanetX, PlanetY)) * scale) - PlanetRadius;
    float ground = length(d / vec2(1.0, 0.23)) - PlanetRadius * 0.9;
    float blackShape = max(1.0 - smoothstep(-pixel, pixel, sphere),
                           1.0 - smoothstep(-pixel, pixel, ground));
    float rim = max(1.0 - smoothstep(pixel, pixel * 2.5, abs(sphere)),
                    1.0 - smoothstep(pixel, pixel * 2.5, abs(ground)));
    cinematic = mix(cinematic, vec3(0.018), blackShape * silhouette);
    cinematic = mix(cinematic, vec3(0.92), rim * silhouette);
    vec3 color = mix(original.rgb, cinematic, Strength * Flash);

    // A single expanding ring, then deterministic converging ink strokes. No per-frame noise.
    float travel = clamp((AgeMs - 22.0) / 190.0, 0.0, 1.0);
    float waveRadius = mix(0.025, 0.92, 1.0 - pow(1.0 - travel, 2.0));
    float wave = 1.0 - smoothstep(pixel, pixel * 3.0, abs(r - waveRadius));
    wave *= smoothstep(18.0, 42.0, AgeMs) * (1.0 - smoothstep(170.0, 340.0, AgeMs));
    float angle = atan(d.y, d.x);
    float sector = floor((angle + 3.14159265) * 9.5492966);
    float lane = fract((angle + 3.14159265) * 9.5492966) - 0.5;
    float seed = hash(sector);
    float lineWidth = mix(0.006, 0.024, seed);
    float speed = 1.0 - smoothstep(lineWidth, lineWidth + 0.012, abs(lane));
    float inner = mix(0.18, 0.42, seed) - travel * 0.10;
    speed *= smoothstep(inner, inner + 0.14, r) * (1.0 - smoothstep(0.65, 1.15, r));
    // Piecewise-linear zigzags create angular energy cracks, all aimed at the impact point.
    float segment = r * 22.0;
    float kink = mix(hash(sector * 31.0 + floor(segment)),
                     hash(sector * 31.0 + floor(segment) + 1.0), fract(segment)) - 0.5;
    float crackDistance = abs(lane + kink * 0.5) * max(r, 0.035);
    float crack = 1.0 - smoothstep(pixel * 0.65, pixel * 1.6, crackDistance);
    crack *= (1.0 - smoothstep(0.22 + travel * 0.5, 0.3 + travel * 0.5, r))
           * smoothstep(0.025, 0.055, r) * step(0.48, seed);
    float reveal = smoothstep(24.0, 65.0, AgeMs);
    float strokes = max(wave, max(speed * reveal * 0.65, crack * reveal));
    float opacity = Strength * mix(0.27, 0.78, Flash);
    // Thin dark under-ink preserves readability over the original bright explosion.
    color = mix(color, vec3(0.035), strokes * opacity * 0.7);
    color = mix(color, vec3(mix(0.62, 0.94, Flash)), strokes * opacity);
    fragColor = vec4(color, original.a);
}
