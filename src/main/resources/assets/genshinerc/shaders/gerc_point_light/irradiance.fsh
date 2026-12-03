#version 150

uniform sampler2D DepthSampler;
uniform vec2 TargetSize;
uniform mat4 Projection;
uniform mat4 InverseProjection;
uniform vec4 LightPosition[64];
uniform vec4 LightPower[64];
uniform float InnerRadius[64];
uniform int Mode;
flat in int lightIndex;
out vec4 fragmentColor;

bool hasSurface(float z) {
    return z > 0.0 && z < 1.0;
}

vec3 viewPosition(vec2 uv, float depth) {
    vec4 p = InverseProjection * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return p.xyz / p.w;
}

vec3 tangent(vec2 uv, vec2 offset, vec3 point) {
    vec2 minUV = vec2(0.5) / vec2(textureSize(DepthSampler, 0));
    vec2 maxUV = 1.0 - minUV;
    vec2 low = clamp(uv - offset, minUV, maxUV);
    vec2 high = clamp(uv + offset, minUV, maxUV);
    float zl = texture(DepthSampler, low).r;
    float zh = texture(DepthSampler, high).r;
    vec3 a = hasSurface(zl) ? point - viewPosition(low, zl) : vec3(0.0);
    vec3 b = hasSurface(zh) ? viewPosition(high, zh) - point : vec3(0.0);
    float limit = max(0.07, abs(point.z) * 0.032);
    bool aValid = length(a) > 1e-5 && length(a) < limit;
    bool bValid = length(b) > 1e-5 && length(b) < limit;
    if (aValid && bValid) {
        float agreement = 1.0 - smoothstep(limit * 0.08, limit * 0.42, abs(a.z - b.z));
        vec3 local = abs(a.z) < abs(b.z) ? a : b;
        return mix(local, (a + b) * 0.5, agreement);
    }
    if (aValid) return a;
    return bValid ? b : vec3(0.0);
}

float visibility(vec3 point, vec3 normal, vec3 ray, float reach) {
    if (reach < 0.36) return 1.0;
    float bias = clamp(-point.z * 0.0026, 0.029, 0.20);
    vec3 origin = point + normal * bias * 1.45;
    vec3 source = point + ray;
    float blocked = 0.0;
    for (int i = 0; i < 7; ++i) {
        float t = (float(i) + 1.0) * 0.119;
        vec3 probe = mix(origin, source, t);
        vec4 clip = Projection * vec4(probe, 1.0);
        if (clip.w <= 0.0) continue;
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (any(lessThanEqual(uv, vec2(0.0))) || any(greaterThanEqual(uv, vec2(1.0)))) continue;
        float d = texture(DepthSampler, uv).r;
        if (!hasSurface(d)) continue;
        float dz = viewPosition(uv, d).z - probe.z;
        float thickness = clamp(0.24 + reach * 0.16, 0.26, 1.28);
        float hit = smoothstep(bias, 2.3 * bias, dz)
                  * (1.0 - smoothstep(thickness * 0.55, thickness, dz));
        blocked += hit;
    }
    return 1.0 - 0.92 * smoothstep(0.35, 2.50, blocked);
}

void main() {
    vec2 uv = gl_FragCoord.xy / TargetSize;
    float depth = texture(DepthSampler, uv).r;
    if (!hasSurface(depth)) discard;

    vec3 point = viewPosition(uv, depth);
    vec4 source = LightPosition[lightIndex];
    vec4 power = LightPower[lightIndex];
    vec3 ray = source.xyz - point;
    float distanceToLight = length(ray);
    if (distanceToLight >= source.w) discard;

    float inner = InnerRadius[lightIndex];
    float q = clamp((distanceToLight - inner) / max(source.w - inner, 0.01), 0.0, 1.0);
    float window = 1.0 - q * q;
    float falloff = window * window / (1.0 + 2.65 * q * q);
    vec2 stepUV = 1.0 / vec2(textureSize(DepthSampler, 0));
    vec3 dx = tangent(uv, vec2(stepUV.x, 0.0), point);
    vec3 dy = tangent(uv, vec2(0.0, stepUV.y), point);
    vec3 normal = cross(dx, dy);
    float normalLength = length(normal);

    float directional = 0.40;
    float shadow = 1.0;
    if (normalLength > 1e-9) {
        normal /= normalLength;
        if (dot(normal, -point) < 0.0) normal = -normal;
        float cosine = dot(normal, ray) / max(distanceToLight, 0.09);
        float direct = max(0.0, (cosine + 0.10) / 1.10);
        float proximity = 1.0 - smoothstep(0.04, 0.24, distanceToLight);
        directional = mix(0.09 + 0.91 * direct, 0.69, proximity);
        if (falloff * directional > 0.035) shadow = visibility(point, normal, ray, distanceToLight);
    }

    float attenuation = falloff * directional * shadow;
    vec3 energy = max(power.rgb, vec3(0.0)) * attenuation;
    if (Mode == 2) {
        float level = clamp(max(energy.r, max(energy.g, energy.b)) * 0.78, 0.0, 1.0);
        fragmentColor = vec4(level, level * power.a, 0.0, 0.0);
    } else {
        float weight = max(energy.r, max(energy.g, energy.b));
        fragmentColor = vec4(energy, weight * power.a);
    }
}
