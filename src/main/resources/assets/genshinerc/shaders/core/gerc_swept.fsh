#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

uniform float GercTime;

uniform vec3 RootColor;
uniform vec3 TipColor;
uniform vec3 CoreColor;

uniform vec4 Flow;
uniform vec4 Shape;
uniform vec4 Emission;
uniform vec4 Surface;

in vec2 meshUv;
in vec4 meshColor;

out vec4 fragColor;

float hash21(vec2 p) {
    vec3 p3 = fract(
        vec3(p.xyx) * 0.1031
    );

    p3 += dot(
        p3,
        p3.yzx + 33.33
    );

    return fract(
        (p3.x + p3.y) * p3.z
    );
}

float noise2D(vec2 p) {
    vec2 base = floor(p);
    vec2 part = fract(p);

    part = part * part
        * (3.0 - 2.0 * part);

    float a = hash21(base);
    float b = hash21(base + vec2(1.0, 0.0));
    float c = hash21(base + vec2(0.0, 1.0));
    float d = hash21(base + vec2(1.0, 1.0));

    return mix(
        mix(a, b, part.x),
        mix(c, d, part.x),
        part.y
    );
}

float textureMask(
    sampler2D source,
    vec2 uv
) {
    vec4 sampleColor = texture(
        source,
        uv
    );

    return clamp(
        sampleColor.r * sampleColor.a,
        0.0,
        1.0
    );
}

void main() {
    vec2 uv = clamp(meshUv, 0.0, 1.0);

    float u = uv.x;

    float blade = 1.0 - uv.y;

    float time = GercTime;

    float flowA = Flow.x;
    float flowB = Flow.y;
    float tiling = max(Flow.z, 0.01);
    float distortion = Flow.w;

    float rootFade = Shape.x;
    float tipPower = Shape.y;
    float dissolve = Shape.z;
    float softness = max(Shape.w, 0.005);

    float intensity = Emission.x;
    float edgePower = Emission.y;
    float corePower = Emission.z;
    float tipBoost = Emission.w;

    float detailMix = Surface.x;
    float noiseStrength = Surface.y;
    float pulse = Surface.z;
    float tintAmount = Surface.w;

    vec2 noiseUv = vec2(
        u * 7.0 - time * 1.2,
        blade * 3.5 + time * 0.17
    );

    float noiseA = noise2D(noiseUv);

    float noiseB = noise2D(
        noiseUv * 2.13 + vec2(
            time * 0.52,
            -time * 0.23
        )
    );

    float noise = noiseA * 0.7
        + noiseB * 0.3;

    float offset = (
        noise - 0.5
    ) * distortion;

    float displacedV = clamp(
        uv.y + offset
            * sin(blade * 3.14159265),
        0.001,
        0.999
    );

    vec2 uvA = vec2(
        fract(u * tiling - time * flowA),
        displacedV
    );

    vec2 uvB = vec2(
        fract(
            u * tiling * 1.47
            - time * flowB
            + noise * 0.08
        ),
        displacedV
    );

    float maskA = textureMask(
        Sampler0,
        uvA
    );

    float maskB = textureMask(
        Sampler1,
        uvB
    );

    float mask = mix(
        maskA,
        max(maskA, maskB),
        detailMix
    );

    mask *= mix(
        1.0,
        0.6 + noise * 0.8,
        noiseStrength
    );

    float root = rootFade <= 0.0001
        ? 1.0
        : smoothstep(
            0.0,
            rootFade,
            blade
        );

    float radial = pow(
        clamp(blade, 0.0, 1.0),
        max(tipPower, 0.01)
    );

    float tip = smoothstep(
        0.72,
        1.0,
        blade
    );

    float edge = exp(
        -abs(blade - 0.94) * 35.0
    );

    float core = smoothstep(
        0.48,
        0.97,
        mask
    );

    float dissolveField = mask * 0.7
        + noise * 0.3;

    float threshold = dissolve
        + (1.0 - u) * 0.12;

    float coverage = smoothstep(
        threshold,
        threshold + softness,
        dissolveField
    );

    float dissolveEdge = coverage
        * (1.0 - smoothstep(
            threshold + softness,
            threshold + softness * 2.0,
            dissolveField
        ));

    float breathing = 1.0
        + sin(
            time * 6.0
            + u * 4.0
        ) * pulse * 0.22;

    vec3 gradient = mix(
        RootColor,
        TipColor,
        radial
    );

    vec3 color = gradient;

    color += CoreColor
        * core
        * corePower;

    color += CoreColor
        * edge
        * edgePower;

    color += TipColor
        * dissolveEdge
        * 0.34;

    color *= 1.0
        + tip * tipBoost;

    color *= intensity * breathing;

    color *= mix(
        vec3(1.0),
        meshColor.rgb,
        tintAmount
    );

    float alpha = meshColor.a
        * root
        * coverage
        * clamp(
            mask * 1.7
            + edge * mask * 0.45,
            0.0,
            1.0
        );

    if (alpha < 0.003) {
        discard;
    }

    fragColor = vec4(
        max(color, vec3(0.0)),
        clamp(alpha, 0.0, 1.0)
    );
}
