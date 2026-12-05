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
    if (total <= 0.0 || accumulated.a <= 0.0) return vec3(0.0);

    float strongest = min(total, accumulated.a);
    float additional = total - strongest;
    float allowed = strongest + 0.32 * strongest * additional / (0.70 * strongest + additional);
    return energy * min(allowed / total, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 energy = resolveOverlap(texelFetch(LightSampler, pixel, 0));
    if (peak(energy) <= 0.0) discard;

    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    vec3 base = clamp(scene, 0.0, 1.0);
    float luma = dot(base, LUMA);
    float shadow = 1.0 - smoothstep(0.06, 0.42, luma);
    float highlight = smoothstep(0.32, 0.93, luma);
    float response = mix(0.76, 0.35, highlight) + 0.12 * shadow;
    float modeGain = Mode == 1 ? 1.0 : 0.5;

    vec3 available = 1.0 - base;
    float room = 1.0 - peak(base);
    vec3 headroom = mix(available, vec3(room), 0.30);
    vec3 delta = energy * headroom * response * modeGain;
    float excess = peak(delta / max(available, vec3(0.000001)));
    delta /= max(1.0, excess);
    fragmentColor = vec4(scene + delta, 1.0);
}
