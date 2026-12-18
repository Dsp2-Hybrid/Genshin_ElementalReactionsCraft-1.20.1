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
    float cut=smoothstep(.01,.39,u)*(1.0-smoothstep(.84,.999,u));
    float noiseA=texture(Sampler1,vec2(fract(u*.91-clockTime*.19),v*.75+.07)).g;
    float noiseB=texture(Sampler1,vec2(fract(u*2.4+clockTime*.27),v*.53+.14)).g;
    // Soft veil and a dense, asymmetric leading edge; noise advects independently.
    float ridge=.247+.015*sin(u*8.0-clockTime*1.4);
    float d=(v-ridge)/(.22+1.19*sqrt(cut));
    float n=0.0;
    vec2 pos=vec2(u*5.7-clockTime*.85,d*9.0+noiseA*1.3);
    for(int octave=0;octave<3;octave++) {
        vec2 ip=floor(pos), q=fract(pos);q=q*q*(3.0-2.0*q);
        vec4 h=fract(sin(dot(ip,vec2(37.1,137.7))+vec4(0.,37.1,137.7,174.8))*12441.37);
        n+=mix(mix(h.x,h.y,q.x),mix(h.z,h.w,q.x),q.y)*(.57*exp2(-float(octave)));
        pos=pos*2.13+vec2(.31,clockTime*.13);
    }
    float fogD=d+.101*(n-.5)+.043*(noiseB-.5);
    float spine=exp(-abs(d)*102.0);
    float aura=exp(-abs(d)*17.0);
    float fog=exp(-abs(fogD-.13)*5.7)*smoothstep(.14,.83,n+.12*noiseB);
    float rose=exp(-abs(fogD-.19)*10.0)*smoothstep(.28,.8,noiseA+.22*n);
    float stream=0.;
    for(int i=0;i<3;i++) {
        float k=float(i);
        float lane=fogD-.055-.071*k-.034*sin(9.*u+2.8*k-clockTime*1.6);
        stream+=exp(-abs(lane)*92.)*smoothstep(.41,.94,n+.37*sin(13.*u+3.*k-clockTime*2.));
    }
    vec2 grid=vec2(u*46.-clockTime*.75,fogD*27.);
    vec2 cell=floor(grid);float seed=fract(sin(dot(cell,vec2(41.31,17.53)))*3718.52);
    vec2 point=fract(grid)-.5+.35*vec2(sin(seed*24.),cos(seed*19.));
    float dust=exp(-length(point*vec2(.63,1.))*13.)*smoothstep(.64,.94,seed)*exp(-abs(fogD-.10)*5.);
    float idx=floor(u*5.);
    vec2 g=vec2((fract(u*5.)-.5-.19*sin(idx*21.))*.71,d+.067+.068*sin(idx*8.6));
    float star=(.62+.38*cos(clockTime*4.4+idx*3.4))*(exp(-length(g)*51.)+exp(-abs(g.x)*355.-abs(g.y)*38.)+exp(-abs(g.y)*340.-abs(g.x)*39.));
    emission=vec3(.22,.31,.88)*fog+vec3(.88,.31,.46)*rose+vec3(.33,.53,.97)*aura
            +vec3(1.27,1.26,1.39)*spine+vec3(.59,.49,.92)*stream+vec3(1.9,1.64,1.34)*(star+dust);
    float coverage=cut*clamp(.78*spine+.42*aura+.72*fog+.33*rose+.42*stream+star+1.5*dust,0.,1.);
    float opacity=coverage;
    if(opacity<.012) discard;
#if LFX_PARTICLE_MOTION
#if LFX_TRANSLUCENT_VELOCITY_COLOR_REPLAY
    lfxMotionVelocityEligible = (opacity - 1.0 / 255.0 - 0.3333) >= 0.0;
#else
    if (opacity - 1.0 / 255.0 - 0.3333 < 0.0) discard;
#endif
#endif
    fragColor = lfx_apply_material_fog(vec4(emission, opacity));
}
