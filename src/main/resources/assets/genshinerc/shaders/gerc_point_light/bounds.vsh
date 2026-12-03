#version 150

uniform vec4 LightBounds[64];
flat out int lightIndex;

void main() {
    lightIndex = gl_InstanceID;
    vec4 bounds = LightBounds[lightIndex];
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    gl_Position = vec4(mix(bounds.xy, bounds.zw, corner), 0.0, 1.0);
}
