#version 150
uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform sampler2D DepthSampler;
uniform float SceneDepth;
uniform float FocusX;
uniform float FocusY;
uniform float Clock;
uniform float Profile;
uniform float Shade;
uniform float Bloom;
uniform float Warp;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / max(OutSize, vec2(1.0));
    vec2 delta = texCoord - vec2(FocusX, FocusY);
    vec2 p = delta * vec2(OutSize.x / OutSize.y, 1.0);
    float r = length(p);
    float lens = smoothstep(0.025, 0.12, r) * (1.0 - smoothstep(0.13, 0.56, r));
    float ripple = sin(43.0 * r - Clock * .29 + 1.3 * sin(p.y * 15.0 + Clock * .13));
    vec2 uv = texCoord + delta * (lens * Warp * ripple * .014);
    uv = clamp(uv, pixel * .5, 1.0 - pixel * .5);
    float visible = step(SceneDepth, texture(DepthSampler, texCoord).r);
    if (visible == 0.0 || texture(DepthSampler, uv).r < SceneDepth) uv = texCoord;
    vec4 raw = texture(DiffuseSampler, uv);
    vec3 tint = Profile < .5 ? vec3(.10,.86,.84) :
        (Profile < 1.5 ? vec3(.94,.088,.16) : vec3(.63,.29,1.0));
    float rim = smoothstep(.13,.69,length(texCoord-.5));
    float depth = Profile < .5 ? .44 : (Profile < 1.5 ? .33 : .31);
    float mask = Shade * (depth + .23 * rim);
    vec3 scene = raw.rgb * (1.0 - mask * (1.0 - .25 * tint));
    float response = visible * exp(-8.0*r*r);
    vec3 bloom = mix(tint,vec3(1.0),.4) * (.045 + .18*response) * Bloom * visible;
    vec3 spill = tint * (Shade * .036 + .045 * Bloom) * response;
    fragColor = vec4(scene + (spill + bloom) * (1.0 - scene), raw.a);
}
