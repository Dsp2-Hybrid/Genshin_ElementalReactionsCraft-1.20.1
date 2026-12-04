#version 150

uniform sampler2D LightSampler;
uniform sampler2D SceneSampler;
uniform sampler2D VanillaLightmap;
uniform int Mode;

out vec4 fragmentColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

float peak(vec3 color) {
    return max(color.r, max(color.g, color.b));
}

vec3 vanillaResponse(float amount) {
    float level = clamp(amount, 0.0, 1.0) * 15.0;
    int low = int(floor(level));
    int high = min(low + 1, 15);
    vec3 unlit = texelFetch(VanillaLightmap, ivec2(0, 0), 0).rgb;
    vec3 a = texelFetch(VanillaLightmap, ivec2(low, 0), 0).rgb;
    vec3 b = texelFetch(VanillaLightmap, ivec2(high, 0), 0).rgb;
    return max(mix(a, b, fract(level)) - unlit, vec3(0.0));
}

vec3 coloredResponse(vec4 accumulated, vec3 base) {
    vec3 energy = max(accumulated.rgb, vec3(0.0));
    float strength = peak(energy);
    float ambient = clamp(accumulated.a / max(dot(energy, LUMA), 0.000001), 0.0, 1.0);
    float luma = dot(base, LUMA);
    float shadow = 1.0 - smoothstep(0.055, 0.42, luma);
    float highlight = smoothstep(0.38, 0.92, luma);

    float ceiling = mix(0.44, 0.19, ambient) * mix(1.0, 0.56, highlight);
    float sensitivity = 0.69 * (1.0 + shadow * mix(0.43, 0.14, ambient));
    float response = ceiling * (1.0 - exp(-min(strength * sensitivity / ceiling, 24.0)));

    vec3 hue = energy / strength;
    vec3 surface = mix(vec3(0.73), vec3(0.66) + 0.34 * base, 0.50);
    return hue * response * surface;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 accumulated = texelFetch(LightSampler, pixel, 0);
    if (peak(accumulated.rgb) <= 0.000001) discard;

    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    vec3 base = clamp(scene, 0.0, 1.0);
    vec3 incident = Mode == 2 ? vanillaResponse(accumulated.r) : coloredResponse(accumulated, base);
    vec3 headroom = 1.0 - base;
    vec3 delta = headroom * incident;
    float modeGain = Mode == 1 ? 1.0 : 0.5;
    fragmentColor = vec4(scene + delta * modeGain, 1.0);
}
