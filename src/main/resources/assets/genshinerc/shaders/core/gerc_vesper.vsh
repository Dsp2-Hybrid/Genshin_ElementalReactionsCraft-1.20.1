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
out vec2 patchCorner;
flat out vec2 patchWarp;

void main() {
    arcLength = (float(UV2.x & 65535) + 65536.*float(UV2.y & 65535))/2048.;
    patchCorner=vec2(UV1 & ivec2(1));
    patchWarp=vec2(UV1 >> ivec2(1))/8192.;
    meshUv = UV0;
    meshColor = Color;

    gl_Position = ProjMat
        * ModelViewMat
        * vec4(Position, 1.0);
}
