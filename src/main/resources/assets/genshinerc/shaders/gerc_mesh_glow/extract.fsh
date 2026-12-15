#version 330 core

uniform sampler2D Source;

uniform vec2 Texel;

uniform float Threshold;
uniform float Knee;
uniform float Limit;

in vec2 screenUv;

out vec4 fragColor;

vec3 sampleEmission(vec2 uv) {
    vec3 color = max(
        texture(Source, uv).rgb,
        vec3(0.0)
    );

    float high = max(
        color.r,
        max(color.g, color.b)
    );

    if (high <= 0.000001) {
        return vec3(0.0);
    }

    float knee = max(
        Knee,
        0.0001
    );

    float soft = clamp(
        high - Threshold + knee,
        0.0,
        knee * 2.0
    );

    soft = soft * soft / (
        4.0 * knee + 0.0001
    );

    float contribution = max(
        high - Threshold,
        soft
    );

    contribution = clamp(
        contribution / high,
        0.0,
        1.0
    );

    vec3 extracted = color * contribution;

    float peak = max(
        extracted.r,
        max(extracted.g, extracted.b)
    );

    float safeLimit = max(
        Limit,
        0.001
    );

    if (peak > safeLimit) {
        extracted *= safeLimit / peak;
    }

    return extracted;
}

void main() {
    vec2 d = Texel * 0.5;

    vec3 result = vec3(0.0);

    result += sampleEmission(
        screenUv + vec2(-d.x, -d.y)
    );

    result += sampleEmission(
        screenUv + vec2(d.x, -d.y)
    );

    result += sampleEmission(
        screenUv + vec2(-d.x, d.y)
    );

    result += sampleEmission(
        screenUv + vec2(d.x, d.y)
    );

    fragColor = vec4(
        result * 0.25,
        0.0
    );
}
