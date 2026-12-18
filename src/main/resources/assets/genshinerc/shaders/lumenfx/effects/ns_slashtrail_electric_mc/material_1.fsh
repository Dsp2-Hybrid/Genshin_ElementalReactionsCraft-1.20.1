#version 330
#moj_import <lumenfx:material_view.glsl>
#moj_import <lumenfx:material_fog.glsl>
in vec3 effectPositionNoOffsets;
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
vec4 lfx_unpack_normal_rg(vec4 sampleValue) { vec2 xy = sampleValue.rg * 2.0 - 1.0; return vec4(xy, sqrt(clamp(1.0 - dot(xy, xy), 0.0, 1.0)), 1.0); }
float lfx_positive_pow(float b, float e) { return b <= 2.980233e-8 ? 0.0 : pow(b, e); }
float lfx_fmod(float x, float y) { return x - y * trunc(x / y); }
float lfx_smoothstep(float a, float b, float x) { float t = clamp((x-a)/(b-a), 0.0, 1.0); return t*t*(3.0-2.0*t); }
vec3 lfx_hsv_to_rgb(vec3 hsv) { float h = hsv.r; vec3 rgb = clamp(vec3(abs(h * 6.0 - 3.0) - 1.0, 2.0 - abs(h * 6.0 - 2.0), 2.0 - abs(h * 6.0 - 4.0)), 0.0, 1.0); return ((rgb - 1.0) * hsv.y + 1.0) * hsv.z; }
vec4 lfx_hsv_to_rgb(vec4 hsv) { return vec4(lfx_hsv_to_rgb(hsv.rgb), hsv.a); }
vec3 lfx_rgb_to_hsv(vec3 rgb) { vec4 p = (rgb.g < rgb.b) ? vec4(rgb.bg, -1.0, 2.0 / 3.0) : vec4(rgb.gb, 0.0, -1.0 / 3.0); vec4 q = (rgb.r < p.x) ? vec4(p.xyw, rgb.r) : vec4(rgb.r, p.yzx); float chroma = q.x - min(q.w, q.y); float hue = abs((q.w - q.y) / (6.0 * chroma + 1e-10) + q.z); vec3 hcv = vec3(hue, chroma, q.x); float s = hcv.y / (hcv.z + 1e-10); return vec3(hcv.x, s, hcv.z); }
vec4 lfx_rgb_to_hsv(vec4 rgb) { return vec4(lfx_rgb_to_hsv(rgb.rgb), rgb.a); }
vec2 lfx_positive_pow(vec2 b, vec2 e) { return vec2(lfx_positive_pow(b.x, e.x), lfx_positive_pow(b.y, e.y)); }
vec2 lfx_fmod(vec2 x, vec2 y) { return x - y * trunc(x / y); }
vec2 lfx_smoothstep(vec2 a, vec2 b, vec2 x) { vec2 t = clamp((x-a)/(b-a), 0.0, 1.0); return t*t*(3.0-2.0*t); }
vec3 lfx_positive_pow(vec3 b, vec3 e) { return vec3(lfx_positive_pow(b.x, e.x), lfx_positive_pow(b.y, e.y), lfx_positive_pow(b.z, e.z)); }
vec3 lfx_fmod(vec3 x, vec3 y) { return x - y * trunc(x / y); }
vec3 lfx_smoothstep(vec3 a, vec3 b, vec3 x) { vec3 t = clamp((x-a)/(b-a), 0.0, 1.0); return t*t*(3.0-2.0*t); }
vec4 lfx_positive_pow(vec4 b, vec4 e) { return vec4(lfx_positive_pow(b.x, e.x), lfx_positive_pow(b.y, e.y), lfx_positive_pow(b.z, e.z), lfx_positive_pow(b.w, e.w)); }
vec4 lfx_fmod(vec4 x, vec4 y) { return x - y * trunc(x / y); }
vec4 lfx_smoothstep(vec4 a, vec4 b, vec4 x) { vec4 t = clamp((x-a)/(b-a), 0.0, 1.0); return t*t*(3.0-2.0*t); }
float lfx_fast_acos(float inputValue) {
    float magnitude = abs(inputValue);
    float angle = (1.5707963267948966 - 0.156583 * magnitude) * sqrt(1.0 - magnitude);
    return inputValue >= 0.0 ? angle : 3.141592653589793 - angle;
}
float lfx_fast_asin(float inputValue) {
    return 1.5707963267948966 - lfx_fast_acos(inputValue);
}
float lfx_fast_atan_polynomial(float ratio) {
    float squared = ratio * ratio;
    return ((0.0872929 * squared - 0.301895) * squared + 1.0) * ratio;
}
float lfx_fast_atan(float inputValue) {
    float magnitude = abs(inputValue);
    bool belowOne = magnitude < 1.0;
    float angle = lfx_fast_atan_polynomial(belowOne ? magnitude : 1.0 / magnitude);
    if (!belowOne) angle = 1.5707963267948966 - angle;
    return inputValue < 0.0 ? -angle : angle;
}
float lfx_fast_atan2(float y, float x) {
    float absoluteX = abs(x), absoluteY = abs(y);
    float angle = lfx_fast_atan_polynomial(min(absoluteX, absoluteY) / max(absoluteX, absoluteY));
    if (absoluteY > absoluteX) angle = 1.5707963267948966 - angle;
    if (x < 0.0) angle = 3.141592653589793 - angle;
    return y < 0.0 ? -angle : angle;
}
vec2 lfx_fast_asin(vec2 value) { return vec2(lfx_fast_asin(value.x), lfx_fast_asin(value.y)); }
vec2 lfx_fast_acos(vec2 value) { return vec2(lfx_fast_acos(value.x), lfx_fast_acos(value.y)); }
vec2 lfx_fast_atan(vec2 value) { return vec2(lfx_fast_atan(value.x), lfx_fast_atan(value.y)); }
vec2 lfx_fast_atan2(vec2 y, vec2 x) { return vec2(lfx_fast_atan2(y.x, x.x), lfx_fast_atan2(y.y, x.y)); }
vec3 lfx_fast_asin(vec3 value) { return vec3(lfx_fast_asin(value.x), lfx_fast_asin(value.y), lfx_fast_asin(value.z)); }
vec3 lfx_fast_acos(vec3 value) { return vec3(lfx_fast_acos(value.x), lfx_fast_acos(value.y), lfx_fast_acos(value.z)); }
vec3 lfx_fast_atan(vec3 value) { return vec3(lfx_fast_atan(value.x), lfx_fast_atan(value.y), lfx_fast_atan(value.z)); }
vec3 lfx_fast_atan2(vec3 y, vec3 x) { return vec3(lfx_fast_atan2(y.x, x.x), lfx_fast_atan2(y.y, x.y), lfx_fast_atan2(y.z, x.z)); }
vec4 lfx_fast_asin(vec4 value) { return vec4(lfx_fast_asin(value.x), lfx_fast_asin(value.y), lfx_fast_asin(value.z), lfx_fast_asin(value.w)); }
vec4 lfx_fast_acos(vec4 value) { return vec4(lfx_fast_acos(value.x), lfx_fast_acos(value.y), lfx_fast_acos(value.z), lfx_fast_acos(value.w)); }
vec4 lfx_fast_atan(vec4 value) { return vec4(lfx_fast_atan(value.x), lfx_fast_atan(value.y), lfx_fast_atan(value.z), lfx_fast_atan(value.w)); }
vec4 lfx_fast_atan2(vec4 y, vec4 x) { return vec4(lfx_fast_atan2(y.x, x.x), lfx_fast_atan2(y.y, x.y), lfx_fast_atan2(y.z, x.z), lfx_fast_atan2(y.w, x.w)); }
vec4 lfx_sample_Sampler0(vec2 uv) { return texture(Sampler0, uv); }
vec4 lfx_sample_Sampler1(vec2 uv) { return texture(Sampler1, uv); }
layout(std140) uniform EffectFrame { vec4 EffectClock; vec4 MaterialParameters; vec4 EffectTimeData; };
in vec2 effectUV;
in vec2 effectUV1;
in vec4 effectColor;
in vec4 effectParticle;
in vec4 effectCustom;
in float effectDynamicValid;
in vec2 effectNextUV; in vec2 effectUnflippedUV; in vec2 effectNextUnflippedUV;
in float effectSubImageLerp;
flat in vec4 effectSpriteVelocity; flat in vec2 effectSpriteSize; flat in float effectSpriteRotation;
flat in vec3 effectParticleCenter;
out vec4 fragColor;
vec2 lfx_material_coordinate(int coordinate) { switch (coordinate) {
case 0: return effectUV;
default: return vec2(0.0); } }
void main() {
    bool astral = MaterialParameters.w == -72.0;
    bool tuned = astral || MaterialParameters.w == -71.0;
    vec2 uv = lfx_material_coordinate(0);
    float n = texture(Sampler1, uv * 2.0 + EffectClock.w * vec2(0.1, 1.0), EffectClock.y).r;
    float m = texture(Sampler0, uv + vec2(n * 0.1), EffectClock.y).r;
    float d = (int(effectDynamicValid) & 1) != 0 ? effectCustom.r : 1.0;
    float rawOpacity = m * effectColor.a * (n + d);
    if (tuned) rawOpacity *= MaterialParameters.y;
    float opacity = clamp(rawOpacity, 0.0, 1.0);
    vec3 c = max(effectColor.rgb, vec3(0.0));
    float peak = max(max(c.r, c.g), c.b);
    // Keep the masked draw pass; bound the output even when the particle color spikes.
    float energy=max(0.0,peak*m);
    float hot=energy/(energy+2.4);
    float tail=smoothstep(.31,.93,rawOpacity);
    vec3 emission=mix(vec3(.72,.115,.026),vec3(1.86,.55,.095),hot)*mix(.58,1.0,tail);
#if LFX_PARTICLE_POINT_SHADOW || LFX_PARTICLE_CUSTOM_DEPTH
    if (rawOpacity < 0.3333) discard;
#else
    // The masked pass cannot fade through alpha. Use a narrow emissive skirt and
    // keep the core above the bloom knee as the last atlas frames thin out.
    float edge=clamp(fwidth(rawOpacity),.025,.19);
    float coreMask=smoothstep(.3333-edge,.3333+edge,rawOpacity);
    float skirt=smoothstep(.085,.335,rawOpacity);
    if(skirt<.025) discard;
    vec3 hotCore=mix(vec3(1.47,.395,.055),vec3(1.78,.50,.077),hot);
    emission=mix(vec3(.83,.155,.018)*skirt,hotCore,coreMask);
#endif
    opacity = 1.0;
    if(MaterialParameters.w == -83.) {
        if(rawOpacity<.46) discard;
        float knot=smoothstep(.43,.88,rawOpacity);
        emission=mix(vec3(.26,.32,.73),vec3(1.4,1.23,1.15),knot)*MaterialParameters.x;
    }
    fragColor = lfx_apply_material_fog(vec4(emission, opacity));
}