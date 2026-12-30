#version 330

in vec3 Position;
in vec2 UV0;
in vec4 Color;

layout(std140) uniform Matrices {
    mat4 ModelViewMat;
    mat4 ProjMat;
} matrices;

#define ModelViewMat matrices.ModelViewMat
#define ProjMat matrices.ProjMat

out vec2 TexCoord;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    TexCoord = UV0;
}