#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 texCoord;
out vec4 tint;
out vec3 worldDir;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    gl_Position.z = gl_Position.w * 0.999999;
    texCoord = UV0;
    tint = Color;
    worldDir = normalize(Position);
}
