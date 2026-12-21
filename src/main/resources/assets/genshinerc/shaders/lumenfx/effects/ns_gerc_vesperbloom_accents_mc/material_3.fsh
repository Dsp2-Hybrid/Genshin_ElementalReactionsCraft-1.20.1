#version 330
#moj_import <lumenfx:material_view.glsl>
#moj_import <lumenfx:material_fog.glsl>
#if LFX_NANITE_MATERIAL
vec3 effectPositionNoOffsets;
#else
in vec3 effectPositionNoOffsets;
#endif
#if LFX_NANITE_MATERIAL
#moj_import <lumenfx:nanite/material_geometry.glsl>
LfxNaniteMaterialGeometry lfxNaniteGeometry;
vec4 lfxNaniteUvDx[4]; vec4 lfxNaniteUvDy[4];
vec3 lfxNaniteNoOffsetDx, lfxNaniteNoOffsetDy;
#else
#endif
#if LFX_NANITE_MATERIAL
vec3 lfx_material_world_dx(bool noOffsets) { return (noOffsets ? lfxNaniteNoOffsetDx : lfxNaniteGeometry.positionDx); }
vec3 lfx_material_world_dy(bool noOffsets) { return (noOffsets ? lfxNaniteNoOffsetDy : lfxNaniteGeometry.positionDy); }
#else
vec3 lfx_material_world_dx(bool noOffsets) { return dFdx(noOffsets ? (effectPosition.xzy * 100.0) : effectPosition.xzy * 100.0); }
vec3 lfx_material_world_dy(bool noOffsets) { return dFdy(noOffsets ? (effectPosition.xzy * 100.0) : effectPosition.xzy * 100.0); }
#endif
uniform sampler2D Sampler0;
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
#if LFX_NANITE_MATERIAL
vec4 lfx_sample_grad_Sampler0(vec2 uv, vec2 dx, vec2 dy, float bias) { float scale = exp2(bias); return textureGrad(Sampler0, uv, dx * scale, dy * scale); }
#else
vec4 lfx_sample_grad_Sampler0(vec2 uv, vec2 dx, vec2 dy, float bias) { return texture(Sampler0, uv, bias); }
#endif
layout(std140) uniform MaterialInstance { vec4 LfxMaterialParameterValues[1]; };
layout(std140) uniform EffectFrame { vec4 EffectClock; vec4 MaterialParameters; vec4 EffectTimeData; };
#if LFX_NANITE_MATERIAL
vec2 effectUV;
#else
in vec2 effectUV;
#endif
#if LFX_NANITE_MATERIAL
vec2 effectUV1;
#else
in vec2 effectUV1;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectColor;
#else
in vec4 effectColor;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectParticle;
#else
in vec4 effectParticle;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectCustom;
#else
in vec4 effectCustom;
#endif
#if LFX_NANITE_MATERIAL
float effectDynamicValid;
#else
in float effectDynamicValid;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectMeshUV01;
#else
in vec4 effectMeshUV01;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectMeshUV23;
#else
in vec4 effectMeshUV23;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectMeshUV45;
#else
in vec4 effectMeshUV45;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectMeshUV67;
#else
in vec4 effectMeshUV67;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectVertexColor;
#else
in vec4 effectVertexColor;
#endif
#if LFX_NANITE_MATERIAL
float effectUnmirrored;
#else
in float effectUnmirrored;
#endif
#if LFX_NANITE_MATERIAL
vec4 effectMeshVelocity;
#else
in vec4 effectMeshVelocity;
#endif
vec2 lfx_mesh_coordinate(int channel) {
vec4 coordinates = channel < 2 ? effectMeshUV01 : channel < 4 ? effectMeshUV23 : channel < 6 ? effectMeshUV45 : effectMeshUV67; return (channel & 1) == 0 ? coordinates.xy : coordinates.zw;
}
#if LFX_NANITE_MATERIAL
vec3 effectParticleCenter;
#else
in vec3 effectParticleCenter;
#endif
out vec4 fragColor;
vec2 lfx_material_coordinate(int coordinate) { switch (coordinate) {
case 0: return lfx_mesh_coordinate(0);
default: return vec2(0.0); } }
vec2 lfx_material_coordinate_dx(int coordinate) {
#if LFX_NANITE_MATERIAL
vec4 value = lfxNaniteUvDx[coordinate / 2]; return (coordinate & 1) == 0 ? value.xy : value.zw;
#else
return dFdx(lfx_material_coordinate(coordinate));
#endif
}
vec2 lfx_material_coordinate_dy(int coordinate) {
#if LFX_NANITE_MATERIAL
vec4 value = lfxNaniteUvDy[coordinate / 2]; return (coordinate & 1) == 0 ? value.xy : value.zw;
#else
return dFdy(lfx_material_coordinate(coordinate));
#endif
}
float lfx_material_unmirrored_dx() {
#if LFX_NANITE_MATERIAL
return lfxNaniteGeometry.tangentSignDx;
#else
return dFdx(effectUnmirrored);
#endif
}
float lfx_material_unmirrored_dy() {
#if LFX_NANITE_MATERIAL
return lfxNaniteGeometry.tangentSignDy;
#else
return dFdy(effectUnmirrored);
#endif
}
#if LFX_NANITE_MATERIAL
float lfx_material_derivative_value(float finite, float analytic) { return analytic; }
float lfx_material_ddx(float value, float analytic) { return analytic; }
float lfx_material_ddy(float value, float analytic) { return analytic; }
#else
float lfx_material_derivative_value(float finite, float analytic) { return finite; }
float lfx_material_ddx(float value, float analytic) { return dFdx(value); }
float lfx_material_ddy(float value, float analytic) { return dFdy(value); }
#endif
#if LFX_NANITE_MATERIAL
vec2 lfx_material_derivative_value(vec2 finite, vec2 analytic) { return analytic; }
vec2 lfx_material_ddx(vec2 value, vec2 analytic) { return analytic; }
vec2 lfx_material_ddy(vec2 value, vec2 analytic) { return analytic; }
#else
vec2 lfx_material_derivative_value(vec2 finite, vec2 analytic) { return finite; }
vec2 lfx_material_ddx(vec2 value, vec2 analytic) { return dFdx(value); }
vec2 lfx_material_ddy(vec2 value, vec2 analytic) { return dFdy(value); }
#endif
#if LFX_NANITE_MATERIAL
vec3 lfx_material_derivative_value(vec3 finite, vec3 analytic) { return analytic; }
vec3 lfx_material_ddx(vec3 value, vec3 analytic) { return analytic; }
vec3 lfx_material_ddy(vec3 value, vec3 analytic) { return analytic; }
#else
vec3 lfx_material_derivative_value(vec3 finite, vec3 analytic) { return finite; }
vec3 lfx_material_ddx(vec3 value, vec3 analytic) { return dFdx(value); }
vec3 lfx_material_ddy(vec3 value, vec3 analytic) { return dFdy(value); }
#endif
#if LFX_NANITE_MATERIAL
vec4 lfx_material_derivative_value(vec4 finite, vec4 analytic) { return analytic; }
vec4 lfx_material_ddx(vec4 value, vec4 analytic) { return analytic; }
vec4 lfx_material_ddy(vec4 value, vec4 analytic) { return analytic; }
#else
vec4 lfx_material_derivative_value(vec4 finite, vec4 analytic) { return finite; }
vec4 lfx_material_ddx(vec4 value, vec4 analytic) { return dFdx(value); }
vec4 lfx_material_ddy(vec4 value, vec4 analytic) { return dFdy(value); }
#endif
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
#if LFX_NANITE_MATERIAL
#if LFX_NANITE_SOFTWARE_RASTER
    if (!lfx_nanite_material_geometry(lfxNaniteGeometry)) return false;
#else
    if (!lfx_nanite_material_geometry(lfxNaniteGeometry)) discard;
#endif
#endif
#if LFX_NANITE_MATERIAL
    effectPosition = lfxNaniteGeometry.position.xzy * 0.01;
    gl_FragDepth = lfxNaniteGeometry.deviceDepth;
    vec4 lfxNaniteDx, lfxNaniteDy;
    effectPositionNoOffsets = lfx_nanite_vertex_interpolant(lfxNaniteGeometry, 0, lfxNaniteDx, lfxNaniteDy).xyz.xzy * 0.01;
    lfxNaniteNoOffsetDx = lfxNaniteDx.xyz; lfxNaniteNoOffsetDy = lfxNaniteDy.xyz * -NaniteShadingViewport.z;
#if LFX_NANITE_RASTER_MATERIAL && !LFX_NANITE_SOFTWARE_RASTER
    effectMeshUV01 = lfxNaniteCoverageUV01; lfxNaniteUvDx[0] = dFdx(effectMeshUV01); lfxNaniteUvDy[0] = dFdy(effectMeshUV01);
#else
    effectMeshUV01 = lfx_nanite_vertex_interpolant(lfxNaniteGeometry, 1, lfxNaniteUvDx[0], lfxNaniteUvDy[0]);
#endif
    effectMeshUV23 = lfx_nanite_vertex_interpolant(lfxNaniteGeometry, 2, lfxNaniteUvDx[1], lfxNaniteUvDy[1]);
    effectMeshUV45 = lfx_nanite_vertex_interpolant(lfxNaniteGeometry, 3, lfxNaniteUvDx[2], lfxNaniteUvDy[2]);
    effectMeshUV67 = lfx_nanite_vertex_interpolant(lfxNaniteGeometry, 4, lfxNaniteUvDx[3], lfxNaniteUvDy[3]);
    for (int i = 0; i < 4; i++) lfxNaniteUvDy[i] *= -NaniteShadingViewport.z;
    effectUV = effectMeshUV01.xy; effectUV1 = effectMeshUV01.zw;
    effectColor = vec4(1.0); effectVertexColor = lfxNaniteGeometry.color;
    effectParticle = effectCustom = effectMeshVelocity = vec4(0.0); effectDynamicValid = 0.0; effectParticleCenter = vec3(0.0);
    effectUnmirrored = lfxNaniteGeometry.tangentSign;
#endif
    vec3 lfx_value_0 = (vec4(0.100000001490116, 0.319999992847443, 0.819999992847443, 1.0)).rgb;
    vec3 lfx_value_1 = ((lfx_value_0).rgb * vec3(1.08000004291534));
    vec4 lfx_value_2 = lfx_sample_grad_Sampler0(lfx_material_coordinate(0), (lfx_material_coordinate_dx(0) * vec2(1.0, 1.0)), (lfx_material_coordinate_dy(0) * vec2(1.0, 1.0)), EffectClock.y);
    float lfx_value_3 = (lfx_value_2).r;
    float lfx_value_4 = (lfx_value_3 * 0.759999990463257);
    vec3 emission = lfx_value_1;
    float rawOpacity = lfx_value_4;
    vec2 helix = lfx_material_coordinate(0);
    float crest = pow(.5+.5*cos(6.283185*(helix.x-EffectClock.w*vesper.z)),3.);
    emission = mix(emission,vec3(1.21,.54,.77),crest);
    rawOpacity *= .20 + .75*crest;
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
