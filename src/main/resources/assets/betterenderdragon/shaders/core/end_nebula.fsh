#version 150
uniform vec4 ColorModulator;
uniform float GameTime;
in vec3 skyDir;
out vec4 fragColor;

float hash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

float vnoise(vec3 p) {
    vec3 i = floor(p);
    vec3 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(hash3(i), hash3(i + vec3(1, 0, 0)), f.x);
    float b = mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), f.x);
    float c = mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), f.x);
    float d = mix(hash3(i + vec3(0, 1, 1)), hash3(i + vec3(1, 1, 1)), f.x);
    return mix(mix(a, b, f.y), mix(c, d, f.y), f.z);
}

float fbm(vec3 p) {
    float v = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 6; i++) {
        v += amp * vnoise(p);
        p = p * 2.03 + vec3(17.1, 5.3, 9.7);
        amp *= 0.5;
    }
    return v;
}

void main() {
    vec3 d = normalize(skyDir);
    // slow turn around the vertical axis
    float a = GameTime * 6.2831853;
    float ca = cos(a), sa = sin(a);
    vec3 p = vec3(ca * d.x - sa * d.z, d.y, sa * d.x + ca * d.z);

    // 0 at the zenith, 1 at the horizon (and below)
    float v = clamp(acos(clamp(d.y, -1.0, 1.0)) / 1.5707963, 0.0, 1.0);
    vec3 col = vec3(0.12 + 0.40 * v, 0.03 + 0.06 * v, 0.20 + 0.30 * v);

    float neb = fbm(p * 3.0);
    float mask = fbm(p * 1.0 + vec3(7.0, 1.0, 3.0));
    float magenta = max(0.0, neb - 0.42) * 2.6 * max(0.0, mask - 0.45) * 3.2;
    float hz = smoothstep(0.5, 0.9, v);
    float blue = max(0.0, fbm(p * 1.9 + vec3(3.0, 0.0, 5.0)) - 0.30) * 2.2 * hz
            * max(0.0, fbm(p * 0.8 + vec3(11.0, 4.0, 2.0)) - 0.35) * 4.5;
    col += magenta * vec3(0.75, 0.10, 0.60) + blue * vec3(0.10, 0.30, 0.95);

    // stars: one chance per cell of a 3D grid around the camera
    vec3 sp = p * 180.0;
    vec3 cell = floor(sp);
    float h = hash3(cell + 0.5);
    if (h > 0.988) {
        vec3 off = vec3(hash3(cell + 1.3), hash3(cell + 2.7), hash3(cell + 5.1)) * 0.5 + 0.25;
        float dist = length(fract(sp) - off);
        float big = h > 0.9985 ? 1.0 : 0.0;
        float star = smoothstep(0.20 + 0.25 * big, 0.0, dist) * (0.55 + 0.45 * hash3(cell + 8.9));
        star *= 0.85 + 0.15 * sin(GameTime * 24000.0 * 0.15 + h * 400.0);
        float kind = hash3(cell + 3.3);
        vec3 starCol = kind < 0.75 ? vec3(0.92, 0.90, 1.0) : (kind < 0.88 ? vec3(1.0, 0.55, 0.90) : vec3(0.55, 0.78, 1.0));
        col = mix(col, starCol, clamp(star, 0.0, 1.0));
    }

    // below the horizon the void darkens a little
    col *= mix(1.0, 0.55, clamp(-d.y * 2.0, 0.0, 1.0));
    fragColor = vec4(col, 1.0) * ColorModulator;
}
