#version 150
uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Strength;
uniform float Glitch;
uniform float Seed;
in vec2 texCoord;
out vec4 fragColor;

float hash(float a, float b) {
    return fract(sin(a * 127.1 + b * 311.7) * 43758.5453);
}

void main() {
    vec2 uv = texCoord;
    if (Glitch > 0.0) {
        // Sizes are in pixels of a 1920-wide screen, scaled to the real one.
        float k = OutSize.x / 1920.0;
        vec2 px = uv * OutSize;
        float band = floor(uv.y * 18.0);
        float column = floor(px.x / (160.0 * k));
        if (hash(band, Seed) < Glitch && mod(column + band, 3.0) != 0.0) {
            float q = (8.0 + floor(hash(band + 41.0, Seed) * 24.0)) * k;
            float off = (hash(band + 83.0, Seed) - 0.5) * 120.0 * Glitch * k;
            px = vec2(floor(px.x / q) * q + off, floor(px.y / q) * q);
            uv = px / OutSize;
        }
    }
    vec2 center = vec2(0.5);
    vec2 e = uv - center;
    float s = Strength;
    vec2 outUV = clamp(center + e * (1.0 - s), 0.0, 1.0);
    vec2 inUV = clamp(center + e * (1.0 + s), 0.0, 1.0);
    vec4 base = texture(DiffuseSampler, clamp(uv, 0.0, 1.0));
    vec3 zoomedIn = texture(DiffuseSampler, inUV).rgb;
    float r = texture(DiffuseSampler, outUV).r;
    float g = base.g * 0.6 + zoomedIn.g * 0.4;
    float b = zoomedIn.b;
    // A touch of magenta lift while the hit lasts.
    r = r * (1.0 + 3.0 * s) + 0.6 * s;
    b = b * (1.0 + 3.0 * s) + 0.8 * s;
    fragColor = vec4(clamp(vec3(r, g, b), 0.0, 1.0), base.a);
}
