#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 meshUv;
out vec4 meshColor;
out float arcLength;

void main() {
    arcLength = float(UV2.x) / 512.0;
    meshUv = UV0;
    meshColor = Color;

    gl_Position = ProjMat
        * ModelViewMat
        * vec4(Position, 1.0);
}
