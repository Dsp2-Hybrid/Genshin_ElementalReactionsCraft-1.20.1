#version 150
uniform sampler2D DepthSampler;
uniform sampler2D ColorSampler;
uniform mat4 IProjMat;
uniform vec4 LightPos;
uniform vec4 LightColor;

in vec2 texCoord;
out vec4 fragColor;

vec3 viewPosition(vec2 uv, float depth) {
    vec4 point = IProjMat * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return point.xyz / point.w;
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    vec3 point = viewPosition(texCoord, min(depth, 0.999999));
    vec3 crossNormal = cross(dFdx(point), dFdy(point));
    vec3 normal = crossNormal / max(length(crossNormal), 0.000001);
    if (dot(normal, point) > 0.0) normal = -normal;
    if (depth >= 0.999999) discard;

    vec3 ray = LightPos.xyz - point;
    float distanceToLight = length(ray);
    float reach = distanceToLight / max(LightPos.w, 0.0001);
    if (reach >= 1.0) discard;

    float edge = 1.0 - smoothstep(0.10, 1.0, reach);
    float falloff = edge * mix(1.0, 0.48, reach);
    float cosine = dot(normal, ray / max(distanceToLight, 0.001));
    float facing = mix(0.23, 1.0, smoothstep(-0.15, 0.88, cosine));

    vec3 emission = max(LightColor.rgb, vec3(0.0));
    float peak = max(emission.r, max(emission.g, emission.b));
    if (peak < 0.0001) discard;
    vec3 hue = pow(emission / peak, vec3(1.28));
    vec3 scene = clamp(texture(ColorSampler, texCoord).rgb, 0.0, 1.0);
    float luma = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    float ceiling = mix(0.67, 0.44, clamp(LightColor.a, 0.0, 1.0));
    float energy = peak * falloff * facing * mix(0.83, 1.05, luma);
    fragColor = vec4(hue * ceiling * (1.0 - exp(-energy / ceiling)), 0.0);
}
