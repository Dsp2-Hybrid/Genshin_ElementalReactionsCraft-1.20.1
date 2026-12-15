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
    float continuity = 1.0 - smoothstep(0.06, 0.34, abs(a.z - b.z) / limit);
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

float airPrimitive(float x, float h) {
    float x2 = x * x;

    return x * (
        h * h
        - (2.0 / 3.0) * h * x2
        + 0.2 * x2 * x2
    );
}

float integratedAir(
    vec3 direction,
    vec3 center,
    float radius,
    float sceneDistance
) {
    if (radius <= 0.0001) return 0.0;

    float projected = dot(direction, center);

    float perpendicularSquared = max(
        dot(center, center) - projected * projected,
        0.0
    );

    float radiusSquared = radius * radius;

    if (perpendicularSquared >= radiusSquared) {
        return 0.0;
    }

    float chord = sqrt(
        max(radiusSquared - perpendicularSquared, 0.0)
    );

    float lower = max(projected - chord, 0.0);

    float upper = min(
        projected + chord,
        sceneDistance
    );

    if (upper <= lower) return 0.0;

    float a = clamp(
        (lower - projected) / radius,
        -1.0,
        1.0
    );

    float b = clamp(
        (upper - projected) / radius,
        -1.0,
        1.0
    );

    float h = clamp(
        1.0 - perpendicularSquared / radiusSquared,
        0.0,
        1.0
    );

    float integral = max(
        airPrimitive(b, h) - airPrimitive(a, h),
        0.0
    );

    return min(integral * radius, 12.0);
}

vec3 localAirEnergy(
    vec3 direction,
    vec3 center,
    float radius,
    vec3 power,
    float sceneDistance,
    float density
) {
    float path = integratedAir(
        direction,
        center,
        radius,
        sceneDistance
    );

    if (path <= 0.00001) {
        return vec3(0.0);
    }

    float scattered = 1.0 - exp(-path * density);

    float cameraProtection = mix(
        0.28,
        1.0,
        smoothstep(
            0.0,
            max(0.15, radius * 0.85),
            length(center)
        )
    );

    return power
        / (2.60 + peak(power))
        * scattered
        * cameraProtection;
}

void main() {
    ivec2 size = textureSize(DepthSampler, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);

    if (any(greaterThanEqual(pixel, size))) discard;

    vec4 source = LightPosition[lightIndex];
    vec4 light = LightPower[lightIndex];

    vec3 power = max(light.rgb, vec3(0.0));

    float magnitude = peak(power);
    float density = max(light.w, 0.0);

    if (source.w <= 0.0 || magnitude <= 0.0) discard;

    float depth = texelFetch(DepthSampler, pixel, 0).r;

    bool surface = validDepth(depth);

    if (!surface && density <= 0.0) discard;

    vec3 point = viewPosition(
        pixel,
        size,
        surface ? depth : 0.5
    );

    if (any(isnan(point)) || any(isinf(point))) discard;

    vec3 energy = vec3(0.0);

    if (surface) {
        vec3 ray = source.xyz - point;
        float distanceToLight = length(ray);

        if (distanceToLight < source.w) {
            float inner = InnerRadius[lightIndex];

            float q = clamp(
                (distanceToLight - inner)
                    / max(0.01, source.w - inner),
                0.0,
                1.0
            );

            float radial =
                (1.0 - smoothstep(0.06, 1.0, q))
                / (1.0 + 1.60 * q * q);

            vec3 normal = surfaceNormal(pixel, size, point);

            float attenuation =
                radial * diffuse(normal, ray, distanceToLight);

            float block = receiverBlockLight(
                -ray + normal * 0.48
            );

            float reception = mix(
                1.0,
                0.28,
                smoothstep(0.15, 0.96, block)
            );

            energy =
                (power / (2.60 + magnitude))
                * (attenuation * reception);
        }
    }

    if (density > 0.00001) {
        float pointLength = length(point);

        if (pointLength > 0.00001) {
            vec3 direction = point / pointLength;

            float sceneDistance = surface
                ? pointLength
                : length(source.xyz) + source.w;

            energy += localAirEnergy(
                direction,
                source.xyz,
                source.w,
                power,
                sceneDistance,
                density
            );
        }
    }

    if (any(isnan(energy))
        || any(isinf(energy))
        || peak(energy) <= 0.0) {
        discard;
    }

    fragmentColor = vec4(
        energy,
        dot(energy, ENERGY_WEIGHT)
    );
}
