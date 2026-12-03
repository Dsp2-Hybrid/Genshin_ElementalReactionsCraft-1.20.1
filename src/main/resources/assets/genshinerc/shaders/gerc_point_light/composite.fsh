#version 150

uniform sampler2D LightSampler;
uniform sampler2D SceneSampler;
uniform sampler2D VanillaLightmap;
uniform int Mode;
out vec4 fragmentColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

vec3 linear(vec3 value) {
    value = max(value, vec3(0.0));
    return mix(value / 12.92, pow((value + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), value));
}

vec3 display(vec3 value) {
    value = max(value, vec3(0.0));
    return mix(value * 12.92, 1.055 * pow(value, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), value));
}

float peak(vec3 value) {
    return max(value.r, max(value.g, value.b));
}

vec3 vanillaIrradiance(float level) {
    float block = clamp(level, 0.0, 1.0) * 15.0;
    int a = int(floor(block));
    int b = min(a + 1, 15);
    vec3 base = linear(texelFetch(VanillaLightmap, ivec2(0, 0), 0).rgb);
    vec3 low = linear(texelFetch(VanillaLightmap, ivec2(a, 0), 0).rgb);
    vec3 high = linear(texelFetch(VanillaLightmap, ivec2(b, 0), 0).rgb);
    return max(vec3(0.0), mix(low, high, fract(block)) - base);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 accumulated = texelFetch(LightSampler, pixel, 0);
    if (peak(accumulated.rgb) <= 1e-6) discard;

    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    vec3 material = linear(clamp(scene, 0.0, 1.0));
    float luma = dot(material, LUMA);
    float highlights = smoothstep(0.22, 0.92, luma);
    vec3 albedo = clamp(material / max(0.047, 0.53 * sqrt(luma)), 0.0, 0.95);
    vec3 delta;

    if (Mode == 2) {
        vec3 energy = vanillaIrradiance(accumulated.r);
        delta = energy * albedo * (1.0 - 0.50 * highlights);
    } else {
        vec3 energy = max(accumulated.rgb, vec3(0.0));
        float strength = peak(energy);
        float day = clamp(accumulated.a / max(strength, 1e-6), 0.0, 1.0);
        float shadowResponse = 1.0 + (1.0 - smoothstep(0.014, 0.22, luma)) * mix(0.40, 0.12, day);
        float limit = mix(0.73, 0.29, day) * mix(1.0, 0.51, highlights);
        float gain = (Mode == 1 ? 0.73 : 0.86) * shadowResponse;
        float response = limit * (1.0 - exp(-min(24.0, strength * gain / max(0.01, limit))));
        vec3 colored = energy / strength;
        delta = colored * response * albedo;
    }

    float capacity = clamp((1.0 - peak(material)) / max(1e-5, peak(delta)), 0.0, 1.0);
    vec3 lit = display(material + delta * capacity);
    fragmentColor = vec4(scene + max(vec3(0.0), lit - display(material)), 1.0);
}
