#version 150
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in vec4 vertexColor;
in float vertexDistance;
out vec4 fragColor;

void main() {
    vec4 color = vertexColor * ColorModulator;
    float fog = smoothstep(FogStart, max(FogStart + 0.001, FogEnd), vertexDistance) * FogColor.a;
    fragColor = vec4(mix(color.rgb, FogColor.rgb, fog), color.a);
}
