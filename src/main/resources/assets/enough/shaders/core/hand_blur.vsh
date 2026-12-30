#version 330

in vec3 Position;
in vec4 Color;

layout(std140) uniform Matrices {
    mat4 ModelViewMat;
    mat4 ProjMat;
} matrices;

#define ModelViewMat matrices.ModelViewMat
#define ProjMat matrices.ProjMat

out vec2 TexCoord;
out vec4 FragColor;

void main() {
    vec4 pos = ProjMat * ModelViewMat * vec4(Position, 1.0);
    gl_Position = pos;
    TexCoord = pos.xy * 0.5 + 0.5;
    FragColor = Color;
}
