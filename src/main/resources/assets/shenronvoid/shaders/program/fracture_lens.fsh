#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D DepthSampler;
uniform vec2 OutSize;
uniform vec2 Center;
uniform float Radius;
uniform float Weight;
uniform float SceneDepth;
uniform float Phase;
uniform float Gravity;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 aspect = vec2(OutSize.x / OutSize.y, 1.0);
    vec2 delta = (texCoord - Center) * aspect / Radius;
    float d = length(delta);
    vec4 original = texture(DiffuseSampler, texCoord);
    if (d >= 1.0 || texture(DepthSampler, texCoord).r < SceneDepth) {
        fragColor = original;
        return;
    }
    float falloff = 1.0 - smoothstep(0.53, 1.0, d);
    float pull = -0.017 / (0.056 + d*d) * smoothstep(0.2, 0.37, d);
    float ripple = sin(d*27.0 - Phase*1.4 + 1.4*sin(delta.x*8.0 + Phase)) * 0.031;
    vec2 offset = delta * (mix(ripple,pull,Gravity) * Weight * falloff * Radius) / aspect;
    vec2 samplePoint = clamp(texCoord + offset, 0.001, 0.999);
    if (texture(DepthSampler, samplePoint).r < SceneDepth) samplePoint = texCoord;
    fragColor = texture(DiffuseSampler, samplePoint);
}
