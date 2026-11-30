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
    vec3 xy = cross(dFdx(point), dFdy(point));
    vec3 normal = xy / max(length(xy), 0.000001);
    if (dot(normal, point) > 0.0) normal = -normal;
    if (depth >= 1.0) discard;

    vec3 ray = LightPos.xyz - point;
    float distanceToLight = length(ray);
    float reach = distanceToLight / max(LightPos.w, 0.0001);
    if (reach >= 1.0) discard;

    float falloff = 1.0 - smoothstep(0.04, 1.0, reach);
    float facing = 0.59 + 0.41 * max(0.0, dot(normal, ray / max(distanceToLight, 0.001)));
    vec3 surface = clamp(texture(ColorSampler, texCoord).rgb, vec3(0.0), vec3(1.0));
    float luma = dot(surface, vec3(0.2126, 0.7152, 0.0722));
    float exposure = clamp(LightColor.a, 0.0, 1.0);
    float material = mix(0.88, 1.06, luma);
    float ceiling = mix(0.79, 0.56, exposure);
    vec3 light = max(LightColor.rgb, vec3(0.0)) * falloff * facing * material * 0.82;
    fragColor = vec4(ceiling * (vec3(1.0) - exp(-light / ceiling)), 0.0);
}
