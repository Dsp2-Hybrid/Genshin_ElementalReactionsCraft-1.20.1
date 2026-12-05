#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 CoatingModelView;
uniform mat4 CoatingProjection;
uniform mat4 EntityInverse;

out vec3 modelPosition;
out vec2 bodyUV;
out vec3 lightColor;
out float opacity;
out float viewDistance;

void main() {
    vec4 view = CoatingModelView * vec4(Position, 1.0);
    gl_Position = CoatingProjection * view;
    modelPosition = (EntityInverse * vec4(Position, 1.0)).xyz;
    bodyUV = UV0;
    lightColor = texelFetch(Sampler2, clamp(UV2 / 16, ivec2(0), ivec2(15)), 0).rgb;
    opacity = Color.a;
    viewDistance = length(view.xyz);
}
