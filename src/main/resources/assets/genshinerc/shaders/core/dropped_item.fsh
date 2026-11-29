#version 150

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec4 vertexColor;
in float vertexDistance;

out vec4 fragColor;

void main() {
    vec4 material = vertexColor * ColorModulator;
    if (material.a <= 0.002) discard;

    vec3 rgb = clamp(material.rgb, vec3(0.0), vec3(1.0));
    float feather = 1.0 - material.a;
    vec3 lit = mix(pow(rgb, vec3(0.94)), rgb, feather);
    float fog = smoothstep(FogStart, max(FogStart + 0.0001, FogEnd), vertexDistance) * FogColor.a;
    fragColor = vec4(mix(lit, FogColor.rgb, fog), material.a);
}
