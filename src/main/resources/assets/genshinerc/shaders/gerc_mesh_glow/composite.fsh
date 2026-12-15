#version 330 core

uniform sampler2D Source;

uniform float Intensity;
uniform float Saturation;
uniform float Protection;

uniform vec3 Tint;

in vec2 screenUv;

out vec4 fragColor;

void main() {
    vec3 glow = max(
        texture(Source, screenUv).rgb,
        vec3(0.0)
    );

    float luminance = dot(
        glow,
        vec3(0.2126, 0.7152, 0.0722)
    );

    glow = mix(
        vec3(luminance),
        glow,
        Saturation
    );

    glow = max(
        glow * Tint * Intensity,
        vec3(0.0)
    );

    float peak = max(
        glow.r,
        max(glow.g, glow.b)
    );

    glow /= 1.0 + peak * Protection;

    fragColor = vec4(
        glow,
        0.0
    );
}
