#version 150

uniform sampler2D DepthSampler;
uniform mat4 InverseProjection;
uniform vec4 LightPosition[64];
uniform vec4 LightPower[64];
uniform float InnerRadius[64];
uniform int Mode;

flat in int lightIndex;
out vec4 fragmentColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

bool validDepth(float depth) {
    return depth >= 0.0 && depth < 1.0;
}

vec3 viewPosition(ivec2 pixel, ivec2 size, float depth) {
    vec2 uv = (vec2(pixel) + 0.5) / vec2(size);
    vec4 view = InverseProjection * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return view.xyz / view.w;
}

vec3 depthTangent(ivec2 pixel, ivec2 axis, ivec2 size, vec3 point) {
    ivec2 low = clamp(pixel - axis, ivec2(0), size - ivec2(1));
    ivec2 high = clamp(pixel + axis, ivec2(0), size - ivec2(1));
    float lowDepth = texelFetch(DepthSampler, low, 0).r;
    float highDepth = texelFetch(DepthSampler, high, 0).r;
    vec3 a = validDepth(lowDepth) ? point - viewPosition(low, size, lowDepth) : vec3(0.0);
    vec3 b = validDepth(highDepth) ? viewPosition(high, size, highDepth) - point : vec3(0.0);

    float limit = max(0.06, abs(point.z) * 0.024);
    float lengthA = length(a);
    float lengthB = length(b);
    bool validA = lengthA > 0.000001 && lengthA < limit;
    bool validB = lengthB > 0.000001 && lengthB < limit;
    if (!validA) return validB ? b : vec3(0.0);
    if (!validB) return a;

    vec3 closest = abs(a.z) <= abs(b.z) ? a : b;
    float continuity = 1.0 - smoothstep(0.06 * limit, 0.34 * limit, abs(a.z - b.z));
    return mix(closest, (a + b) * 0.5, continuity);
}

float diffuse(ivec2 pixel, ivec2 size, vec3 point, vec3 ray, float distanceToLight) {
    vec3 dx = depthTangent(pixel, ivec2(1, 0), size, point);
    vec3 dy = depthTangent(pixel, ivec2(0, 1), size, point);
    vec3 normal = cross(dx, dy);
    float magnitude = length(normal);
    if (magnitude < 0.000000001) return 0.32;

    normal /= magnitude;
    if (dot(normal, point) > 0.0) normal = -normal;
    float incidence = dot(normal, ray) / max(0.03, distanceToLight);
    float reflected = clamp((incidence + 0.12) / 1.12, 0.0, 1.0);
    float close = 1.0 - smoothstep(0.03, 0.17, distanceToLight);
    return mix(0.12 + 0.88 * reflected, 0.68, close);
}

void main() {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    if (any(greaterThanEqual(pixel, size))) discard;

    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (!validDepth(depth)) discard;

    vec3 point = viewPosition(pixel, size, depth);
    vec4 source = LightPosition[lightIndex];
    vec3 ray = source.xyz - point;
    float distanceToLight = length(ray);
    if (distanceToLight >= source.w) discard;

    float inner = InnerRadius[lightIndex];
    float q = clamp((distanceToLight - inner) / max(0.01, source.w - inner), 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.06, 1.0, q);
    float radial = edge / (1.0 + 2.0 * q * q);
    float attenuation = radial * diffuse(pixel, size, point, ray, distanceToLight);

    vec4 power = LightPower[lightIndex];
    vec3 energy = max(power.rgb, vec3(0.0)) * attenuation;
    if (Mode == 2) {
        float level = clamp(max(energy.r, max(energy.g, energy.b)) * 0.78, 0.0, 1.0);
        fragmentColor = vec4(level, 0.0, 0.0, 0.0);
    } else {
        fragmentColor = vec4(energy, dot(energy, LUMA) * power.a);
    }
}
