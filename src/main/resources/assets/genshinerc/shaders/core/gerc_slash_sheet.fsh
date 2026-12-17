#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float GercTime;
uniform vec3 Root;
uniform vec3 Tip;
uniform vec3 Core;
uniform float Intensity;
uniform float Opacity;
uniform float Speed;
uniform float Detail;
uniform float Edge;
in vec2 meshUv;
in vec4 meshColor;
out vec4 fragColor;

void main() {
    vec2 uv = clamp(meshUv, vec2(0.0005, 0.002), vec2(0.9995, 0.998));
    vec3 base = texture(Sampler0, uv).rgb;
    vec3 flow = texture(Sampler1, uv - vec2(GercTime * Speed, 0.0)).rgb;
    float filaments = flow.r * (0.8 + 0.2 * flow.g) + flow.b;
    vec3 color = mix(Root, Tip, base.b) + Core * (Edge * base.g + Detail * filaments);
    fragColor = vec4(color * meshColor.rgb * Intensity, base.r * Opacity * meshColor.a);
}
