#version 330
#moj_import <lumenfx:material_view.glsl>
#moj_import <lumenfx:material_fog.glsl>
in vec3 effectPositionNoOffsets;
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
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
vec4 lfx_sample_Sampler2(vec2 uv) { return texture(Sampler2, uv); }
vec4 lfx_sample_Sampler3(vec2 uv) { return texture(Sampler3, uv); }
layout(std140) uniform MaterialInstance { vec4 LfxMaterialParameterValues[1]; };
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
case 1: return effectUV1;
default: return vec2(0.0); } }
vec3 gercProtectEmission(vec3 sourceColor) {
    vec3 c = max(sourceColor, vec3(0.0));
    c *= vec3(1.0, 1.0, 1.0) * 1.0;

    float peak = max(max(c.r, c.g), c.b);

    const float knee = 1.0;
    const float headroom = 5.0;

    if (peak <= knee) {
        return c;
    }

    float excess = peak - knee;

    float mapped = knee
        + headroom * (excess / (headroom + excess));

    return c * (mapped / max(peak, 0.000001));
}

void main() {
    vec4 vesper = LfxMaterialParameterValues[0];
    vec3 lfx_value_0 = (vec4(0.740000009536743, 0.144999995827675, 0.340000003576279, 1.0)).rgb;
    vec3 lfx_value_1 = (vec4(0.100000001490116, 0.319999992847443, 0.819999992847443, 1.0)).rgb;
    vec4 lfx_value_2 = texture(Sampler0, lfx_material_coordinate(0), EffectClock.y);
    float lfx_value_3 = (lfx_value_2).b;
    vec3 lfx_value_4 = mix((lfx_value_0).rgb, (lfx_value_1).rgb, lfx_value_3);
    vec3 lfx_value_5 = (vec4(0.910000026226044, 0.850000023841858, 1.0, 1.0)).rgb;
    float lfx_value_6 = (lfx_value_2).g;
    float lfx_value_7 = (lfx_value_6 * 1.1599999666214);
    float lfx_value_8 = EffectClock.w;
    float lfx_value_9 = (lfx_value_8 * clamp(vesper.z, -2.0, 2.0));
    // Keep UE's lifetime envelope on UV0. Only the two repeating flow channels use the physical distance.
    vec2 arc = lfx_material_coordinate(1);
    float azimuth = arc.y * 6.283185307;
    float wave = .065*sin(5.3*arc.x - 1.6*lfx_value_9 + azimuth) + .045*cos(9.1*arc.x + 2.2*lfx_value_9 - azimuth);
    vec2 lfx_value_10 = vec2(arc.x+.12*sin(azimuth+1.4*lfx_value_9), 3.*arc.y + wave);
    vec3 veil = texture(Sampler1,vec2(.69*arc.x+.17*cos(azimuth),2.*arc.y-.58*wave)+vec2(.28,-.16)*lfx_value_9, EffectClock.y).rgb;
    vec2 lfx_value_11 = (vec2((lfx_value_9 * -0.920000016689301), (lfx_value_9 * 0.170000001788139)) + lfx_value_10);
    vec4 lfx_value_12 = texture(Sampler1, lfx_value_11, EffectClock.y);
    float lfx_value_13 = (lfx_value_12).r;
    vec2 lfx_value_14 = (vec2((lfx_value_9 * -0.370000004768372), (lfx_value_9 * -0.109999999403954)) + lfx_value_10);
    vec4 lfx_value_15 = texture(Sampler2, lfx_value_14, EffectClock.y);
    float lfx_value_16 = (lfx_value_15).r;
    float lfx_value_17 = (lfx_value_16 * 0.670000016689301);
    vec2 lfx_value_18 = (vec2((lfx_value_9 * 0.46000000834465), (lfx_value_9 * 0.25)) + lfx_value_10);
    vec4 lfx_value_19 = texture(Sampler3, lfx_value_18, EffectClock.y);
    float lfx_value_20 = (lfx_value_19).r;
    float lfx_value_21 = (lfx_value_20 * 0.330000013113022);
    float lfx_value_22 = (lfx_value_17 + lfx_value_21);
    float lfx_value_23 = (lfx_value_13 * lfx_value_22);
    float lfx_value_24 = (lfx_value_12).b;
    float lfx_value_25 = (lfx_value_23 + lfx_value_24);
    float lfx_value_26 = (lfx_value_25 * 0.850000023841858);
    float lfx_value_27 = (lfx_value_7 + lfx_value_26);
    vec3 lfx_value_28 = ((lfx_value_5).rgb * vec3(lfx_value_27));
    vec3 lfx_value_29 = (lfx_value_4 + lfx_value_28);
    vec3 lfx_value_30 = (lfx_value_29 * vec3(1.08000004291534));
    float lfx_value_31 = (lfx_value_2).r;
    float lfx_value_32 = (lfx_value_31 * 0.759999990463257);
    float lfx_value_33 = (lfx_value_22 * 0.759999990463257);
    float lfx_value_34 = mix(lfx_value_12.g,veil.g,.44);
    float lfx_value_35 = (lfx_value_34 * 0.939999997615814);
    float lfx_value_36 = (lfx_value_33 + lfx_value_35);
    float lfx_value_37 = (lfx_value_36 + 0.0900000035762787);
    float lfx_value_38 = (lfx_value_6 * 0.469999998807907);
    float lfx_value_39 = (lfx_value_37 + lfx_value_38);
    float lfx_value_40 = (lfx_value_32 * lfx_value_39);
    vec3 emission = lfx_value_30;
    float rawOpacity = lfx_value_40;
    // Keep a readable lip through the eroded pockets, not a full-width white band.
    float crest = lfx_value_2.g;
    float colourDepth = smoothstep(.22, .79, lfx_value_34 + .32 * lfx_value_22);
    emission *= mix(vec3(.58,.66,1.),vec3(1.,.94,.96),colourDepth);
    emission += (lfx_value_12.b + 1.23*veil.b) * vec3(.97,.84,.63);
    rawOpacity = max(rawOpacity * (.52 + .56 * colourDepth), lfx_value_2.r * (.16 + .61*crest));
    emission *= clamp(vesper.x,0.,2.);
    emission /= 1. + .16*max(emission.r,max(emission.g,emission.b));
    float opacity = clamp(rawOpacity*clamp(vesper.y,0.,1.4),0.,.93);
    if (opacity < .002) discard;
#if LFX_PARTICLE_MOTION
#if LFX_TRANSLUCENT_VELOCITY_COLOR_REPLAY
    lfxMotionVelocityEligible = (opacity - 1.0 / 255.0 - 0.3333) >= 0.0;
#else
    if (opacity - 1.0 / 255.0 - 0.3333 < 0.0) discard;
#endif
#endif
    fragColor = lfx_apply_material_fog(vec4(gercProtectEmission(emission), opacity));
}
