#version 150

uniform sampler2D LightSampler;
uniform sampler2D SceneSampler;
uniform int Mode;

out vec4 fragmentColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const vec3 ENERGY_WEIGHT = vec3(0.30, 0.42, 0.28);

float peak(vec3 color) {
    return max(color.r, max(color.g, color.b));
}

vec3 resolveOverlap(vec4 accumulated) {
    vec3 energy = max(accumulated.rgb, vec3(0.0));
    float total = dot(energy, ENERGY_WEIGHT);
    if (total <= 0.000001 || accumulated.a <= 0.000001) return vec3(0.0);

    float strongest = min(total, accumulated.a);
    float additional = max(total / strongest - 1.0, 0.0);
    float allowed = strongest * (1.0 + 0.32 * additional / (0.70 + additional));
    return energy * min(allowed / total, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 energy = resolveOverlap(texelFetch(LightSampler, pixel, 0));
    float strength = peak(energy);
    if (strength <= 0.000001) discard;

    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    vec3 base = clamp(scene, 0.0, 1.0);
    float luma = dot(base, LUMA);
    float shadow = 1.0 - smoothstep(0.055, 0.42, luma);
    float highlight = smoothstep(0.32, 0.91, max(luma, peak(base) * 0.78));
    float ceiling = mix(0.49, 0.23, highlight);
    float sensitivity = mix(0.92, 0.72, highlight) + 0.25 * shadow;
    float response = ceiling * (1.0 - exp(-strength * sensitivity));

    vec3 hue = energy / strength;
    vec3 surface = vec3(0.73) + 0.17 * base;
    float modeGain = Mode == 1 ? 1.0 : 0.5;
    vec3 delta = (vec3(1.0) - base) * hue * response * surface * modeGain;
    fragmentColor = vec4(scene + delta, 1.0);
}
