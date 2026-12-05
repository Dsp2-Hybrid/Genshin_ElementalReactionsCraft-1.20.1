#version 150

uniform sampler2D DepthSampler;
uniform sampler2D BlockLightField;
uniform mat4 InverseProjection;
uniform mat4 InverseView;
uniform vec4 LightPosition[64];
uniform vec4 LightPower[64];
uniform float InnerRadius[64];
uniform vec4 BlockGrid[64];

flat in int lightIndex;
out vec4 fragmentColor;

const vec3 ENERGY_WEIGHT = vec3(0.30, 0.42, 0.28);
const float GRID_EDGE = 7.0;

float peak(vec3 color) {
    return max(color.r, max(color.g, color.b));
}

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

vec3 surfaceNormal(ivec2 pixel, ivec2 size, vec3 point) {
    vec3 dx = depthTangent(pixel, ivec2(1, 0), size, point);
    vec3 dy = depthTangent(pixel, ivec2(0, 1), size, point);
    vec3 normal = cross(dx, dy);
    float magnitude = length(normal);
    if (magnitude < 0.000000001) return vec3(0.0);
    return normal * ((dot(normal, point) > 0.0 ? -1.0 : 1.0) / magnitude);
}

float diffuse(vec3 normal, vec3 ray, float distanceToLight) {
    if (dot(normal, normal) < 0.5) return 0.32;
    float incidence = dot(normal, ray) / max(0.03, distanceToLight);
    float reflected = clamp((incidence + 0.12) / 1.12, 0.0, 1.0);
    float close = 1.0 - smoothstep(0.03, 0.17, distanceToLight);
    return mix(0.12 + 0.88 * reflected, 0.68, close);
}

float receiverBlockLight(vec3 delta) {
    vec4 grid = BlockGrid[lightIndex];
    if (grid.w <= 0.0) return 0.0;

    vec3 worldDelta = (InverseView * vec4(delta, 0.0)).xyz;
    vec3 at = clamp(grid.xyz + worldDelta * grid.w, vec3(0.0), vec3(GRID_EDGE - 1.0));
    float lower = floor(at.z);
    float upper = min(lower + 1.0, GRID_EDGE - 1.0);
    vec2 inverseSize = 1.0 / vec2(textureSize(BlockLightField, 0));
    vec2 uv = (vec2(at.x, at.y + float(lightIndex) * GRID_EDGE) + 0.5) * inverseSize;
    float lo = textureLod(BlockLightField, uv + vec2(lower * GRID_EDGE * inverseSize.x, 0.0), 0.0).r;
    float hi = textureLod(BlockLightField, uv + vec2(upper * GRID_EDGE * inverseSize.x, 0.0), 0.0).r;
    return mix(lo, hi, at.z - lower);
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
    float radial = (1.0 - smoothstep(0.06, 1.0, q)) / (1.0 + 2.0 * q * q);
    vec3 normal = surfaceNormal(pixel, size, point);
    float attenuation = radial * diffuse(normal, ray, distanceToLight);

    vec3 power = max(LightPower[lightIndex].rgb, vec3(0.0));
    float magnitude = peak(power);
    if (magnitude <= 0.000001) discard;
    float signal = magnitude * attenuation;
    float compressed = signal / (1.0 + signal * 0.58);
    float block = receiverBlockLight(-ray + normal * 0.48);
    float reception = mix(1.0, 0.28, smoothstep(0.15, 0.96, block));
    vec3 energy = (power / magnitude) * (compressed * reception);
    fragmentColor = vec4(energy, dot(energy, ENERGY_WEIGHT));
}
