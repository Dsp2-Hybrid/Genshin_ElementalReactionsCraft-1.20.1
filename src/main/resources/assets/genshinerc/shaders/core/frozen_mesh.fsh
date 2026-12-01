#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform int UseBodyMask;
uniform float IceHeight;
uniform vec2 CoatingFog;
uniform vec4 CoatingFogColor;

in vec3 modelPosition;
in vec2 bodyUV;
in vec3 lightColor;
in float opacity;
in float viewDistance;

out vec4 fragColor;

vec3 iceAt(vec2 coord) {
    vec2 dx = dFdx(coord);
    vec2 dy = dFdy(coord);
    return textureGrad(Sampler0, fract(coord), dx, dy).rgb;
}

void main() {
    float body = UseBodyMask == 0 ? 1.0 : texture(Sampler1, bodyUV).a;
    if (body < 0.1 || opacity < 0.004) discard;

    vec3 face = abs(cross(dFdx(modelPosition), dFdy(modelPosition)));
    vec3 weights = pow(max(face / max(max(face.x, face.y), max(face.z, 0.000001)), vec3(0.001)), vec3(5.0));
    weights /= weights.x + weights.y + weights.z;

    float scale = clamp(1.28 / IceHeight, 0.42, 1.75);
    vec3 p = modelPosition * scale;
    vec3 ice = iceAt(p.zy + vec2(0.21, 0.39)) * weights.x
             + iceAt(p.xz + vec2(0.49, 0.12)) * weights.y
             + iceAt(p.xy + vec2(0.08, 0.33)) * weights.z;

    float heightFade = smoothstep(0.0, 1.0, modelPosition.y / max(IceHeight, 0.2));
    float cloudy = 0.5 + 0.5 * sin(p.y * 13.7 + sin(p.x * 7.0 + p.z * 6.0));
    float crack = 1.0 - smoothstep(0.22, 0.62, ice.g);
    float alpha = clamp(opacity * body * (mix(0.69, 1.02, heightFade) + 0.10 * cloudy + 0.45 * crack), 0.0, 0.96);
    vec3 lit = ice * mix(vec3(0.58), lightColor, 0.73);
    float fog = smoothstep(CoatingFog.x, max(CoatingFog.y, CoatingFog.x + 0.001), viewDistance);
    fragColor = vec4(mix(lit, CoatingFogColor.rgb, fog * CoatingFogColor.a), alpha);
}
