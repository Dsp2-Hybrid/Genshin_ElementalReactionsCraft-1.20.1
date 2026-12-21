#version 450
#define LFX_NANITE_VERTEX_MATERIAL 1
#define LFX_PARTICLE_MOTION 1
#define LFX_CUSTOM_SCENE_TEXTURES 0
#define LFX_DEFERRED_SCENE_TEXTURES 0
#moj_import <lumenfx:niagara_mesh_transform.glsl>
#moj_import <lumenfx:nanite/instance_data.glsl>
#moj_import <lumenfx:particle_motion_view.glsl>
layout(local_size_x = 64) in;
layout(std430) readonly buffer NaniteVertexPrimitives { uvec4 lfxNanitePrimitives[]; };
layout(std430) readonly buffer NaniteRasterCommands { uvec4 lfxNaniteRasterCommands[]; };
layout(std430) buffer NaniteVertexGeometry { vec4 lfxNaniteVertices[]; };
layout(std430) writeonly buffer NaniteVertexInterpolants { vec4 lfxNaniteVertexOutputs[]; };
layout(std140) uniform NaniteVertexDispatch { uvec4 NaniteVertexLayout; };
layout(std140) uniform EffectView { vec4 CameraRight; vec4 CameraUp; vec4 Geometry; };
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform NaniteSceneViewProjection { mat4 lfxNaniteSceneViewProjection; };
vec2 effectUV, effectUV1; vec4 effectMeshUV01, effectMeshUV23, effectMeshUV45, effectMeshUV67;
vec4 effectColor, effectVertexColor, effectParticle, effectCustom, effectCustom1, effectCustom2, effectCustom3, effectMeshVelocity;
float effectDynamicValid, effectUnmirrored, effectSubImageLerp; vec2 effectMeshSubUV0, effectMeshSubUV1; vec3 effectParticleCenter;
#define LFX_MATERIAL_FIRST_PERSON_ROOT 1
#define LFX_PRESKIN_POSITION 0
#define LFX_PRESKIN_NORMAL 0
layout(std140) uniform EffectFrame { vec4 EffectClock; vec4 MaterialParameters; vec4 EffectTimeData; };
vec3 lfxVertexMaterialPosition; vec3 lfxVertexMaterialParticleCenter;
vec2 lfx_mesh_coordinate(int channel) { vec4 uv = channel < 2 ? effectMeshUV01 : channel < 4 ? effectMeshUV23 : channel < 6 ? effectMeshUV45 : effectMeshUV67; return (channel & 1) == 0 ? uv.xy : uv.zw; }
#moj_import <lumenfx:material_view.glsl>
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
vec4 lfx_sample_Sampler0(vec2 uv) { return textureLod(Sampler0, uv, 0.0); }
vec3 lfx_material_vertex_current(vec3 position, vec3 particleCenter) {
lfxVertexMaterialPosition = position; lfxVertexMaterialParticleCenter = particleCenter;
vec3 offset = vec3(0.0);
#if LFX_NANITE_VERTEX_MATERIAL
float maximumWpoExtent = uintBitsToFloat(NaniteVertexLayout.w);
if (maximumWpoExtent > 0.0) offset = clamp(offset, vec3(-maximumWpoExtent), vec3(maximumWpoExtent));
#else
#endif
return offset.xzy * 0.01;
}
float lfx_first_person_alpha_current() {
return clamp(1.0, 0.0, 1.0); }
vec3 lfx_material_first_person_current(vec3 position) {
if (EffectTimeData.w < 0.5) return position;
vec3 translated = position.xzy * 100.0;
vec3 firstPerson = mat3(MaterialFirstPersonTransform0.xyz, MaterialFirstPersonTransform1.xyz, MaterialFirstPersonTransform2.xyz) * translated;
#if LFX_NANITE_VERTEX_MATERIAL
if (lfx_nanite_fixed_raster()) return firstPerson.xzy * 0.01;
#endif
return mix(translated, firstPerson, lfx_first_person_alpha_current()).xzy * 0.01; }

#if LFX_PARTICLE_MOTION
vec3 lfx_material_vertex_previous(vec3 position, vec3 particleCenter) {
lfxVertexMaterialPosition = position; lfxVertexMaterialParticleCenter = particleCenter;
vec3 offset = vec3(0.0);
#if LFX_NANITE_VERTEX_MATERIAL
float maximumWpoExtent = uintBitsToFloat(NaniteVertexLayout.w);
if (maximumWpoExtent > 0.0) offset = clamp(offset, vec3(-maximumWpoExtent), vec3(maximumWpoExtent));
#else
#endif
return offset.xzy * 0.01;
}
float lfx_first_person_alpha_previous() {
return clamp(1.0, 0.0, 1.0); }
vec3 lfx_material_first_person_previous(vec3 position) {
if (EffectTimeData.w < 0.5) return position;
vec3 translated = position.xzy * 100.0;
vec3 firstPerson = mat3(MotionFirstPersonTransform0.xyz, MotionFirstPersonTransform1.xyz, MotionFirstPersonTransform2.xyz) * translated;
#if LFX_NANITE_VERTEX_MATERIAL
if (lfx_nanite_fixed_raster()) return firstPerson.xzy * 0.01;
#endif
return mix(translated, firstPerson, lfx_first_person_alpha_previous()).xzy * 0.01; }
#endif

void main() {
    uint vertexIndex = gl_GlobalInvocationID.x + gl_GlobalInvocationID.y * NaniteVertexLayout.z;
    uvec4 lastBin = lfxNaniteRasterCommands[127u];
    uint triangleCount = min(NaniteVertexLayout.x, (lastBin.x + lastBin.z) / 3u);
    if (vertexIndex >= triangleCount * 3u) return;
    uvec4 primitive = lfxNanitePrimitives[vertexIndex / 3u];
    if (primitive.y != NaniteVertexLayout.y) return;
    uint source = vertexIndex * 9u;
    vec3 position = lfxNaniteVertices[source].xyz;
    vec3 previous = lfxNaniteVertices[source + 1u].xyz;
    vec4 normal = lfxNaniteVertices[source + 2u];
    vec3 tangent = lfxNaniteVertices[source + 3u].xyz;
    effectVertexColor = lfxNaniteVertices[source + 4u];
    effectMeshUV01 = lfxNaniteVertices[source + 5u]; effectMeshUV23 = lfxNaniteVertices[source + 6u];
    effectMeshUV45 = effectMeshUV67 = effectMeshUV23.zwzw; effectUV = effectMeshUV01.xy; effectUV1 = effectMeshUV01.zw;
    effectColor = vec4(1.0); effectParticle = effectCustom = effectCustom1 = effectCustom2 = effectCustom3 = effectMeshVelocity = vec4(0.0);
    effectDynamicValid = effectSubImageLerp = 0.0; effectMeshSubUV0 = effectMeshSubUV1 = effectUV; effectParticleCenter = vec3(0.0);
    effectUnmirrored = normal.w * (primitive.w != 0u ? -1.0 : 1.0);
    mat3 instanceLinear; vec3 instanceCenter, inverseScale;
    lfx_nanite_instance_transform(primitive.x, instanceLinear, instanceCenter, inverseScale);
    vec3 currentHost = position.xzy * 0.01; vec3 previousHost = previous.xzy * 0.01;
    vec3 currentOffset = lfx_material_vertex_current(currentHost, effectParticleCenter);
    vec3 previousOffset = lfx_material_vertex_previous(previousHost, effectParticleCenter);
    vec3 currentResult = currentHost; vec3 previousResult = previousHost;
    if (!lfx_nanite_fixed_raster()) { currentResult += currentOffset; previousResult += previousOffset; }
    currentResult = lfx_material_first_person_current(currentResult); previousResult = lfx_material_first_person_previous(previousResult);
    lfxNaniteVertices[source] = vec4(currentResult.xzy * 100.0, 1.0); lfxNaniteVertices[source + 1u] = vec4(previousResult.xzy * 100.0, 1.0);
    uint outputBase = vertexIndex * 5u;
    lfxNaniteVertexOutputs[outputBase] = vec4(position, 1.0);
    lfxNaniteVertexOutputs[outputBase + 1u] = vec4(lfx_mesh_coordinate(0), lfx_mesh_coordinate(1));
    lfxNaniteVertexOutputs[outputBase + 2u] = vec4(lfx_mesh_coordinate(2), lfx_mesh_coordinate(3));
    lfxNaniteVertexOutputs[outputBase + 3u] = vec4(lfx_mesh_coordinate(4), lfx_mesh_coordinate(5));
    lfxNaniteVertexOutputs[outputBase + 4u] = vec4(lfx_mesh_coordinate(6), lfx_mesh_coordinate(7));
}
