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
in vec3 effectParticleCenter;
out vec4 fragColor;
vec2 lfx_material_coordinate(int coordinate) { switch (coordinate) {
case 0: return effectUV;
default: return vec2(0.0); } }
void main() {
    vec3 lfx_value_0 = (vec4(0.589999973773956, 0.209999993443489, 0.419999986886978, 1.0)).rgb;
    vec3 lfx_value_1 = (vec4(0.180000007152557, 0.379999995231628, 0.939999997615814, 1.0)).rgb;
    vec4 lfx_value_2 = texture(Sampler0, lfx_material_coordinate(0), EffectClock.y);
    float lfx_value_3 = (lfx_value_2).b;
    vec3 lfx_value_4 = mix((lfx_value_0).rgb, (lfx_value_1).rgb, lfx_value_3);
    vec3 lfx_value_5 = (vec4(0.850000023841858, 0.910000026226044, 1.0, 1.0)).rgb;
    float lfx_value_6 = (lfx_value_2).g;
    float lfx_value_7 = (lfx_value_6 * 2.59999990463257);
    float lfx_value_8 = EffectClock.w;
    float lfx_value_9 = (lfx_value_8 * 0.509999990463257);
    vec2 lfx_value_10 = (vec2((lfx_value_9 * -1.0), (lfx_value_9 * 0.0)) + lfx_material_coordinate(0));
    vec4 lfx_value_11 = texture(Sampler1, lfx_value_10, EffectClock.y);
    float lfx_value_12 = (lfx_value_11).r;
    float lfx_value_13 = (lfx_value_11).g;
    float lfx_value_14 = (lfx_value_13 * 0.200000002980232);
    float lfx_value_15 = (lfx_value_14 + 0.800000011920929);
    float lfx_value_16 = (lfx_value_12 * lfx_value_15);
    float lfx_value_17 = (lfx_value_11).b;
    float lfx_value_18 = (lfx_value_16 + lfx_value_17);
    float lfx_value_19 = (lfx_value_18 * 0.689999997615814);
    float lfx_value_20 = (lfx_value_7 + lfx_value_19);
    vec3 lfx_value_21 = ((lfx_value_5).rgb * vec3(lfx_value_20));
    vec3 lfx_value_22 = (lfx_value_4 + lfx_value_21);
    vec3 lfx_value_23 = (lfx_value_22 * vec3(1.22000002861023));
    float lfx_value_24 = (lfx_value_2).r;
    float lfx_value_25 = (lfx_value_24 * 0.910000026226044);
    vec3 emission = lfx_value_23;
    float rawOpacity = lfx_value_25;
    vec2 coords=lfx_material_coordinate(0);
    float clockTime=EffectClock.w;
    float u=clamp(coords.x,0.0,1.0), v=coords.y;
    // Coverage from the UE authoring mask, independent of animated light and bloom.
    vec3 mask=lfx_value_2.rgb;
    float t=clockTime*.395;
    vec3 flow=texture(Sampler1,vec2(fract(u-t),v),EffectClock.y).rgb;
    vec3 back=texture(Sampler1,vec2(fract(u*1.63+t*.57),v*.81+.055),EffectClock.y).rgb;
    float life=smoothstep(.002,.19,u)*(1.-smoothstep(.85,.999,u));
    float y=(v-.345)/(.33+.67*sqrt(life));
    float border=smoothstep(.006,.16,v)*(1.-smoothstep(.62,.974,v));
    float body=exp(-pow(abs(y-.033)*4.3,2.));
    float mist=exp(-abs(y-.19+.115*(back.g-.5))*6.)*(.44+.56*flow.g);
    float strand=clamp(flow.r+.52*back.r,0.,1.);
    float pearl=pow(max(0.,cos(9.*u-3.1*clockTime)),8.);
    float peak=mask.g*(.68+.26*pearl);
    vec3 ice=mix(vec3(.26,.26,.63),vec3(.31,.67,.91),mask.b);
    vec3 palette=mix(ice,vec3(.88,.37,.56),smoothstep(.025,.31,y+.07*(back.g-.5)));
    float gain=(MaterialParameters.w==-81.0 || MaterialParameters.w==-80.0)?MaterialParameters.x:.91;
    emission=gain*(palette*(.68+.24*flow.g)+vec3(.81,.85,.96)*peak
           +vec3(.89,.64,.59)*mist*.36+vec3(.38,.57,.88)*strand
           +vec3(.97,.84,.69)*(flow.b+.21*pearl*body));
    emission=emission/(1.+.17*max(emission.r,max(emission.g,emission.b)));
    float opacity=border*min(.83,max(mask.r*.65,life*body*.58)+life*(mist*.19+strand*.15+flow.b*.14));
    if(opacity<.003) discard;
#if LFX_PARTICLE_MOTION
#if LFX_TRANSLUCENT_VELOCITY_COLOR_REPLAY
    lfxMotionVelocityEligible = (opacity - 1.0 / 255.0 - 0.3333) >= 0.0;
#else
    if (opacity - 1.0 / 255.0 - 0.3333 < 0.0) discard;
#endif
#endif
    fragColor = lfx_apply_material_fog(vec4(emission, opacity));
}
