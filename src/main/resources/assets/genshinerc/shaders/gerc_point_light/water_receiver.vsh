#version 150

uniform mat4 WaterView;
uniform mat4 WaterProjection;

uniform vec4 WaterBlocks[64];
uniform vec4 WaterHeights[64];

out vec3 waterViewPosition;
out vec3 waterRelativePosition;
out float waterSource;

const vec2 CORNERS[6] = vec2[6](
    vec2(0.0, 0.0),
    vec2(0.0, 1.0),
    vec2(1.0, 0.0),
    vec2(1.0, 0.0),
    vec2(0.0, 1.0),
    vec2(1.0, 1.0)
);

void main() {
    int index = gl_InstanceID;

    vec4 block = WaterBlocks[index];

    vec4 heights = WaterHeights[index];

    vec2 corner = CORNERS[gl_VertexID];

    float lower = mix(
        heights.x,
        heights.y,
        corner.x
    );

    float upper = mix(
        heights.z,
        heights.w,
        corner.x
    );

    float height = mix(
        lower,
        upper,
        corner.y
    );

    vec3 position = block.xyz + vec3(
        corner.x,
        height - 0.001,
        corner.y
    );

    vec4 view = WaterView * vec4(
        position,
        1.0
    );

    waterViewPosition = view.xyz;

    waterRelativePosition = position;

    waterSource = block.w;

    gl_Position = WaterProjection * view;
}
