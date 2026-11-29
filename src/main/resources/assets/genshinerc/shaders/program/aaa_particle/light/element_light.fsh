#version 150
uniform sampler2D DepthSampler;
uniform sampler2D ColorSampler;
uniform mat4 IProjMat;
uniform vec4 LightPos;
uniform vec4 LightColor;

in vec2 texCoord;
out vec4 fragColor;

vec3 viewPos(vec2 uv, float depth) {
    vec4 projected = IProjMat * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    return projected.xyz / projected.w;
}

void main() {
    float depth = texture(DepthSampler, texCoord).r;
    vec3 position = viewPos(texCoord, min(depth, 0.999999));
    vec3 normal = cross(dFdx(position), dFdy(position));
    normal /= max(0.000001, length(normal));
    if (dot(normal, position) > 0.0) normal = -normal;
    if (depth >= 1.0) discard;

    vec3 toLight = LightPos.xyz - position;
    float distanceToLight = length(toLight);
    float falloff = clamp(1.0 - distanceToLight / LightPos.w, 0.0, 1.0);
    if (falloff <= 0.0) discard;

    float facing = 0.37 + 0.63 * max(0.0, dot(normal, toLight / max(distanceToLight, 0.0001)));
    vec3 scene = clamp(texture(ColorSampler, texCoord).rgb, 0.0, 1.0);
    float sceneLight = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    float exposure = max(LightColor.a, 0.6 * sceneLight);
    float knee = mix(0.80, 0.34, exposure);
    vec3 raw = max(LightColor.rgb, vec3(0.0)) * (0.34 + 0.66 * sceneLight) * falloff * falloff * facing;
    vec3 contribution = knee * (vec3(1.0) - exp(-raw / knee));
    fragColor = vec4(contribution, 0.0);
}
