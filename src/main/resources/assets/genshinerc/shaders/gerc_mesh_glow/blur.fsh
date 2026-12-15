#version 330 core

uniform sampler2D Source;

uniform vec2 Direction;

uniform float Radius;

in vec2 screenUv;

out vec4 fragColor;

void main() {
    vec2 stepUv = Direction * Radius;

    vec3 result = texture(
        Source,
        screenUv
    ).rgb * 0.2270270270;

    result += texture(
        Source,
        screenUv + stepUv * 1.3846153846
    ).rgb * 0.3162162162;

    result += texture(
        Source,
        screenUv - stepUv * 1.3846153846
    ).rgb * 0.3162162162;

    result += texture(
        Source,
        screenUv + stepUv * 3.2307692308
    ).rgb * 0.0702702703;

    result += texture(
        Source,
        screenUv - stepUv * 3.2307692308
    ).rgb * 0.0702702703;

    fragColor = vec4(
        max(result, vec3(0.0)),
        0.0
    );
}
