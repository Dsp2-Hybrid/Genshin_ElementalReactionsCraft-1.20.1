#version 330 core

uniform sampler2D Source;

uniform float Intensity;
uniform float Saturation;
uniform float Protection;

uniform vec3 Tint;
uniform float WideBand;

in vec2 screenUv;

out vec4 fragColor;

void main() {
    vec3 glow = max(
        texture(Source, screenUv).rgb,
        vec3(0.0)
    );

    float luminance = dot(
        glow,
        vec3(0.2126, 0.7152, 0.0722)
    );

    glow = mix(
        vec3(luminance),
        glow,
        Saturation
    );

    glow = max(
        glow * Tint * Intensity,
        vec3(0.0)
    );

    // Cooler scattered light on the wide lobe, with the luminous centre kept neutral.
    if (WideBand > .5) {
        float cool = smoothstep(-.035,.12,glow.b-glow.r);
        glow = mix(glow, glow * mix(vec3(1.09,.85,.96),vec3(.71,.91,1.17),cool).rgb, .69);
    }

    if (WideBand > 1.5) {
        // Only the third scale carries an opalescent, wider penumbra. Never sample the scene.
        float energy = max(glow.r,max(glow.g,glow.b));
        vec3 tint = mix(vec3(.61,.64,1.13), vec3(.52,.86,1.12),smoothstep(.012,.16,energy));
        glow = mix(glow,energy*tint,.56);
        glow *= 1. + .58*(1.-smoothstep(.01,.15,energy));
    }

    float peak = max(
        glow.r,
        max(glow.g, glow.b)
    );

    glow /= 1.0 + peak * Protection;

    fragColor = vec4(
        glow,
        0.0
    );
}
