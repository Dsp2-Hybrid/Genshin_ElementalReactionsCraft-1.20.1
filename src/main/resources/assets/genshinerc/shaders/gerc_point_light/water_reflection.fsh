#version 150

uniform sampler2D DepthSampler;

uniform mat4 InverseProjection;

uniform mat4 WaterView;

uniform vec4 WaterLightPosition[8];
uniform vec4 WaterLightPower[8];

uniform int WaterLightCount;

uniform vec3 CameraPhase;

uniform float WaterTime;
uniform float Rain;
uniform float SpecularStrength;
uniform float ReflectionStrength;
uniform float Roughness;
uniform float WaveAmplitude;
uniform float WaveSpeed;
uniform float DepthTolerance;
uniform float MaximumDistance;

uniform int DebugMode;

in vec3 waterViewPosition;
in vec3 waterRelativePosition;
in float waterSource;

out vec4 fragmentColor;

const vec3 ENERGY_WEIGHT = vec3(
    0.30,
    0.42,
    0.28
);

float peak(vec3 color) {
    return max(
        color.r,
        max(color.g, color.b)
    );
}

vec3 reconstruct(
    ivec2 pixel,
    ivec2 size,
    float depth
) {
    vec2 uv = (
        vec2(pixel) + 0.5
    ) / vec2(size);

    vec4 view = InverseProjection * vec4(
        uv * 2.0 - 1.0,
        depth * 2.0 - 1.0,
        1.0
    );

    if (abs(view.w) < 0.000001) {
        return vec3(0.0);
    }

    return view.xyz / view.w;
}

vec3 safeNormal(vec3 value) {
    float magnitude = length(value);

    if (magnitude < 0.000001) {
        return vec3(0.0, 1.0, 0.0);
    }

    return value / magnitude;
}

vec3 waterNormal() {
    vec3 dx = dFdx(waterRelativePosition);

    vec3 dy = dFdy(waterRelativePosition);

    vec3 base = safeNormal(
        cross(dx, dy)
    );

    if (base.y < 0.0) {
        base = -base;
    }

    vec2 world =
        waterRelativePosition.xz
        + CameraPhase.xz;

    float t = WaterTime * WaveSpeed;

    float waveA = sin(
        world.x * 2.4
        + world.y * 1.7
        + t * 1.45
    );

    float waveB = cos(
        world.y * 3.1
        - world.x * 1.3
        - t * 1.1
    );

    float waveC = sin(
        world.x * 5.2
        + world.y * 4.1
        + t * 2.2
    );

    float amplitude =
        WaveAmplitude
        * mix(1.20, 1.0, waterSource)
        * (1.0 + Rain * 0.65);

    vec3 perturbation = vec3(
        waveA + waveC * 0.28,
        0.0,
        waveB + waveC * 0.32
    ) * amplitude;

    vec3 normalWorld = safeNormal(
        base + perturbation
    );

    return safeNormal(
        mat3(WaterView) * normalWorld
    );
}

float fresnelWater(float ndv) {
    float f0 = 0.02037;

    return f0
        + (1.0 - f0)
        * pow(
            1.0 - clamp(ndv, 0.0, 1.0),
            5.0
        );
}

float distribution(
    float ndh,
    float roughness
) {
    float a = roughness * roughness;

    float a2 = a * a;

    float d =
        ndh * ndh * (a2 - 1.0)
        + 1.0;

    return a2 / max(
        3.14159265359 * d * d,
        0.00001
    );
}

float geometryVisibility(
    float ndv,
    float ndl,
    float roughness
) {
    float k = roughness + 1.0;

    k = k * k * 0.125;

    float gv = ndv / max(
        ndv * (1.0 - k) + k,
        0.0001
    );

    float gl = ndl / max(
        ndl * (1.0 - k) + k,
        0.0001
    );

    return gv * gl;
}

vec3 lightContribution(
    int index,
    vec3 normal,
    vec3 viewDirection,
    float ndv,
    float roughness
) {
    vec4 lightPosition =
        WaterLightPosition[index];

    vec4 lightPower =
        WaterLightPower[index];

    vec3 ray =
        lightPosition.xyz
        - waterViewPosition;

    float distanceToLight = length(ray);

    float radius = lightPosition.w;

    if (distanceToLight <= 0.0001
        || distanceToLight >= radius) {
        return vec3(0.0);
    }

    vec3 direction = ray / distanceToLight;

    float ndl = max(
        dot(normal, direction),
        0.0
    );

    if (ndl <= 0.0001) {
        return vec3(0.0);
    }

    vec3 halfway = safeNormal(
        viewDirection + direction
    );

    float ndh = max(
        dot(normal, halfway),
        0.0
    );

    float vdh = max(
        dot(viewDirection, halfway),
        0.0
    );

    float radial =
        1.0 - smoothstep(
            0.05,
            1.0,
            distanceToLight / radius
        );

    float attenuation =
        radial * radial
        / (1.0 + 0.22
            * distanceToLight
            * distanceToLight);

    float f = fresnelWater(vdh);

    float d = distribution(
        ndh,
        roughness
    );

    float g = geometryVisibility(
        ndv,
        ndl,
        roughness
    );

    float specular =
        d * g * f
        / max(
            4.0 * ndv * ndl,
            0.001
        );

    specular = specular
        / (1.0 + specular * 0.35);

    vec3 reflectionDirection =
        reflect(-viewDirection, normal);

    float projected = dot(
        ray,
        reflectionDirection
    );

    float reflectedEnergy = 0.0;

    if (projected > 0.0) {
        vec3 closest =
            ray
            - reflectionDirection
            * projected;

        float sourceSize = max(
            0.055,
            lightPower.w
        );

        float spread =
            sourceSize
            + projected * roughness * 0.38;

        float q =
            dot(closest, closest)
            / max(
                spread * spread,
                0.0001
            );

        reflectedEnergy =
            exp(-q * 1.55)
            * fresnelWater(ndv)
            * 3.0;
    }

    float combined =
        specular
            * SpecularStrength
            * ndl
        + reflectedEnergy
            * ReflectionStrength;

    vec3 power = max(
        lightPower.rgb,
        vec3(0.0)
    );

    float magnitude = peak(power);

    return power
        / (2.60 + magnitude)
        * combined
        * attenuation;
}

void main() {
    vec3 normal = waterNormal();

    ivec2 size = textureSize(
        DepthSampler,
        0
    );

    ivec2 pixel = ivec2(
        gl_FragCoord.xy
    );

    if (any(lessThan(pixel, ivec2(0)))
        || any(greaterThanEqual(pixel, size))) {
        discard;
    }

    if (waterViewPosition.z >= -0.025) {
        discard;
    }

    float waterDistance =
        length(waterViewPosition);

    if (waterDistance > MaximumDistance) {
        discard;
    }

    float depth = texelFetch(
        DepthSampler,
        pixel,
        0
    ).r;

    if (depth >= 1.0 || depth < 0.0) {
        discard;
    }

    vec3 scenePosition = reconstruct(
        pixel,
        size,
        depth
    );

    if (any(isnan(scenePosition))
        || any(isinf(scenePosition))) {
        discard;
    }

    float sceneDistance =
        length(scenePosition);

    float tolerance =
        DepthTolerance
        + waterDistance * 0.0015;

    float depthDifference =
        sceneDistance - waterDistance;

    if (depthDifference < -tolerance) {
        discard;
    }

    if (depthDifference > tolerance) {
        discard;
    }

    vec3 viewDirection =
        safeNormal(-waterViewPosition);

    float ndv = max(
        dot(normal, viewDirection),
        0.0
    );

    if (ndv <= 0.0001) {
        discard;
    }

    float roughness = clamp(
        Roughness + Rain * 0.12,
        0.04,
        1.0
    );

    vec3 energy = vec3(0.0);

    for (int i = 0; i < 8; i++) {
        if (i >= WaterLightCount) {
            break;
        }

        energy += lightContribution(
            i,
            normal,
            viewDirection,
            ndv,
            roughness
        );
    }

    float lod = 1.0 - smoothstep(
        MaximumDistance * 0.72,
        MaximumDistance,
        waterDistance
    );

    energy *= lod;

    if (DebugMode == 1) {
        energy = vec3(
            0.05,
            0.55,
            0.80
        );
    } else if (DebugMode == 2) {
        energy =
            (normal * 0.5 + 0.5)
            * 0.65;
    } else if (DebugMode == 3) {
        energy = vec3(
            clamp(
                abs(depthDifference)
                    / max(tolerance, 0.0001),
                0.0,
                1.0
            ),
            0.2,
            0.1
        );
    }

    if (any(isnan(energy))
        || any(isinf(energy))
        || peak(energy) <= 0.00001) {
        discard;
    }

    energy = clamp(
        energy,
        vec3(0.0),
        vec3(3.0)
    );

    fragmentColor = vec4(
        energy,
        dot(energy, ENERGY_WEIGHT)
    );
}
