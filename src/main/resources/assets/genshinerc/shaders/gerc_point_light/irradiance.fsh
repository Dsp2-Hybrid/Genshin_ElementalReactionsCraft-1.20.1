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

const int GERC_OCC_OFFSET = 448;
const int GERC_OCC_EDGE = 49;
const int GERC_OCC_STEPS = 96;

bool gercSolid(
    ivec3 cell,
    int edge
) {
    if (any(lessThan(cell, ivec3(0)))
        || any(greaterThanEqual(cell, ivec3(edge)))) {
        return false;
    }

    ivec2 p = ivec2(
        cell.x + cell.z * edge,
        GERC_OCC_OFFSET
            + lightIndex * GERC_OCC_EDGE
            + cell.y
    );

    return texelFetch(
        BlockLightField,
        p,
        0
    ).r > 0.5;
}

vec3 gercLightLocal(
    int halfEdge
) {
    vec4 grid = BlockGrid[lightIndex];

    float inverseStep = max(
        grid.w,
        0.00001
    );

    float stepSize = round(
        1.0 / inverseStep
    );

    vec3 fractional = clamp(
        (grid.xyz - vec3(3.0)) * stepSize
            + vec3(0.5),
        vec3(0.0),
        vec3(0.999999)
    );

    return vec3(float(halfEdge))
        + fractional;
}

bool gercVisible(
    vec3 viewDelta,
    float radius
) {
    int halfEdge = clamp(
        int(ceil(radius)),
        1,
        24
    );

    int edge = halfEdge * 2 + 1;

    vec3 origin = gercLightLocal(
        halfEdge
    );

    vec3 delta = (
        InverseView * vec4(
            viewDelta,
            0.0
        )
    ).xyz;

    if (any(isnan(delta))
        || any(isinf(delta))) {
        return false;
    }

    float realDistance = length(delta);

    if (realDistance < 0.002) {
        return true;
    }

    vec3 destination = origin + delta;

    ivec3 cell = ivec3(floor(origin));
    ivec3 target = ivec3(floor(destination));

    if (gercSolid(cell, edge)) {
        return false;
    }

    if (all(equal(cell, target))) {
        return true;
    }

    ivec3 stepDirection = ivec3(sign(delta));

    vec3 directionAbs = abs(delta);

    vec3 tDelta = vec3(1.0)
        / max(
            directionAbs,
            vec3(0.0000001)
        );

    vec3 nextBoundary = vec3(cell)
        + max(
            vec3(stepDirection),
            vec3(0.0)
        );

    vec3 tMax = abs(
        nextBoundary - origin
    ) * tDelta;

    if (directionAbs.x < 0.0000001) {
        tMax.x = 1e20;
    }

    if (directionAbs.y < 0.0000001) {
        tMax.y = 1e20;
    }

    if (directionAbs.z < 0.0000001) {
        tMax.z = 1e20;
    }

    for (int i = 0; i < GERC_OCC_STEPS; i++) {
        float nextT = min(
            tMax.x,
            min(tMax.y, tMax.z)
        );

        if (nextT > 1.000001) {
            return true;
        }

        if (tMax.x <= nextT + 0.000001) {
            cell.x += stepDirection.x;
            tMax.x += tDelta.x;
        }

        if (tMax.y <= nextT + 0.000001) {
            cell.y += stepDirection.y;
            tMax.y += tDelta.y;
        }

        if (tMax.z <= nextT + 0.000001) {
            cell.z += stepDirection.z;
            tMax.z += tDelta.z;
        }

        if (gercSolid(cell, edge)) {
            return false;
        }

        if (all(equal(cell, target))) {
            return true;
        }
    }

    return false;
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
    ivec2 size = textureSize(
        DepthSampler,
        0
    );

    ivec2 pixel = ivec2(gl_FragCoord.xy);

    if (any(greaterThanEqual(pixel, size))) {
        discard;
    }

    vec4 source = LightPosition[lightIndex];
    vec4 light = LightPower[lightIndex];

    vec3 power = max(
        light.rgb,
        vec3(0.0)
    );

    float magnitude = peak(power);

    float density = max(
        light.w,
        0.0
    );

    if (source.w <= 0.0
        || magnitude <= 0.0) {
        discard;
    }

    float depth = texelFetch(
        DepthSampler,
        pixel,
        0
    ).r;

    bool surface = validDepth(depth);

    if (!surface && density <= 0.0) {
        discard;
    }

    vec3 point = viewPosition(
        pixel,
        size,
        surface ? depth : 0.5
    );

    if (any(isnan(point))
        || any(isinf(point))) {
        discard;
    }

    vec3 energy = vec3(0.0);

    if (surface) {
        vec3 ray = source.xyz - point;

        float distanceToLight = length(ray);

        if (distanceToLight < source.w) {
            vec3 normal = surfaceNormal(
                pixel,
                size,
                point
            );

            vec3 receiver = point;

            if (dot(normal, normal) > 0.5) {
                receiver += normal * 0.025;
            } else {
                receiver -= normalize(
                    point + vec3(0.0000001)
                ) * 0.018;
            }

            if (gercVisible(
                receiver - source.xyz,
                source.w
            )) {
                float inner = InnerRadius[lightIndex];

                float q = clamp(
                    (distanceToLight - inner)
                        / max(
                            0.01,
                            source.w - inner
                        ),
                    0.0,
                    1.0
                );

                float radial =
                    (1.0 - smoothstep(
                        0.06,
                        1.0,
                        q
                    ))
                    / (1.0 + 1.60 * q * q);

                float attenuation =
                    radial
                    * diffuse(
                        normal,
                        ray,
                        distanceToLight
                    );

                float block = receiverBlockLight(
                    -ray + normal * 0.48
                );

                float reception = mix(
                    1.0,
                    0.28,
                    smoothstep(
                        0.15,
                        0.96,
                        block
                    )
                );

                energy =
                    (power / (2.60 + magnitude))
                    * (attenuation * reception);
            }
        }
    }

    if (density > 0.00001) {
        float pointLength = length(point);

        if (pointLength > 0.00001) {
            vec3 direction = point / pointLength;

            float sceneDistance = surface
                ? max(0.0, pointLength - 0.018)
                : length(source.xyz) + source.w;

            float projected = dot(
                direction,
                source.xyz
            );

            float perpendicularSquared = max(
                dot(source.xyz, source.xyz)
                    - projected * projected,
                0.0
            );

            float radiusSquared = source.w * source.w;

            if (perpendicularSquared < radiusSquared) {
                float chord = sqrt(
                    max(
                        radiusSquared - perpendicularSquared,
                        0.0
                    )
                );

                float lower = max(
                    projected - chord,
                    0.0
                );

                float upper = min(
                    projected + chord,
                    sceneDistance
                );

                if (upper > lower) {
                    float centerT = clamp(
                        projected,
                        lower,
                        upper
                    );

                    vec3 centerPoint =
                        direction * centerT;

                    bool centerVisible = gercVisible(
                        centerPoint - source.xyz,
                        source.w
                    );

                    float visibility = 0.0;

                    if (centerVisible) {
                        float nearT = mix(
                            lower,
                            centerT,
                            0.55
                        );

                        float farT = mix(
                            centerT,
                            upper,
                            0.45
                        );

                        float visibleNear = gercVisible(
                            direction * nearT - source.xyz,
                            source.w
                        ) ? 1.0 : 0.0;

                        float visibleFar = gercVisible(
                            direction * farT - source.xyz,
                            source.w
                        ) ? 1.0 : 0.0;

                        visibility =
                            0.50
                            + visibleNear * 0.25
                            + visibleFar * 0.25;
                    }

                    if (visibility > 0.0) {
                        energy += localAirEnergy(
                            direction,
                            source.xyz,
                            source.w,
                            power,
                            sceneDistance,
                            density
                        ) * visibility;
                    }
                }
            }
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
