#version 150
uniform sampler2D Sampler0; // UE cross-section envelopes, not the moving microdetail
uniform sampler2D Sampler1; // advected vortex field
uniform sampler2D Sampler2; // Cloud_Blur_M
uniform sampler2D Sampler3; // FractalNoise_M_05
uniform sampler2D Sampler4; // crescent echo
uniform float GercTime;
uniform float GlowPass;
// x energy, y opacity, z rate, w emission weight (never dims the colour pass).
uniform vec4 VesperBase;
uniform vec4 VesperEcho;
uniform vec4 VesperSpark;
uniform vec4 VesperDust;
uniform vec4 VesperStreak;
uniform vec4 VesperHelix;
in vec2 meshUv;
in vec4 meshColor;
in float arcLength;
out vec4 fragColor;

void finishLayer(vec3 rgb, float alpha, vec4 controls, float hot) {
    float coverage = alpha * meshColor.a * controls.y;
    if (coverage < .002 || controls.x <= 0.) discard;
    vec3 light = rgb * controls.x;
    // Only the peaks feed the separate glow buffer. Keep the cloud translucent in daylight.
    if (GlowPass > .5) {
        if (controls.w <= 0.) discard;
        light *= controls.w * hot;
    }
    else light /= 1. + .18*max(light.r, max(light.g,light.b));
    fragColor = vec4(light, min(coverage, 1.));
}

void main() {
    if (meshUv.x > 23.5) {
        // A dark terminator and a luminous crescent on actual half-sphere geometry.
        float rim = pow(meshUv.y, 3.);
        float lit = smoothstep(.04,.68,meshColor.r);
        vec3 hue = mix(vec3(.21,.57,1.08),vec3(1.13,.54,.24),meshColor.g);
        vec3 light = vec3(.029,.033,.084) + hue*(.54*lit+rim*(.65+lit))
                   + vec3(1.22,1.09,.94)*pow(lit,4.)*(.46+.64*rim);
        finishLayer(light,1.25,VesperHelix,1.46);
        return;
    }
    if (meshUv.x > 19.5) {
        bool inner = meshUv.x > 21.5;
        vec2 q = abs(meshUv - vec2(inner ? 22.5 : 20.5,.5))*2.;
        float r = dot(q,q);
        float core = exp(-r*148.) + .48*exp(-q.x*52.-q.y*5.) + .53*exp(-q.x*5.-q.y*52.);
        finishLayer(mix(vec3(1.09,.52,.84),vec3(1.93,1.72,1.33),smoothstep(.0,.61,core)),
                    core+.35*exp(-r*5.),inner ? VesperHelix : VesperStreak,2.06);
        return;
    }
    if (meshUv.x > 15.5) {
        bool inner = meshUv.x > 17.5;
        vec4 control = inner ? VesperHelix : VesperStreak;
        float u = meshUv.x - (inner ? 18. : 16.);
        float v = meshUv.y * 6.2831853;
        float pulse = .74 + .26*cos(7.2*u - GercTime*control.z);
        float tail = pow(max(0.,sin(3.141593*u)),1.2)*(.16+.84*u);
        float facet = .55 + .45*cos(v + 3.6*u-GercTime*control.z);
        vec3 c = mix(inner ? vec3(1.19,.53,.81) : vec3(.52,.77,1.38),
                     inner ? vec3(2.31,1.81,.98) : vec3(1.62,1.91,2.23), facet*pulse);
        finishLayer(c, tail*(.34+.68*facet), control, 2.05);
        return;
    }
    if (meshUv.x > 13.5) {
        vec2 d = (meshUv - vec2(14.5,.5))*2.;
        float r = dot(d,d);
        float mist = exp(-r*4.)*.24 + exp(-r*46.);
        float glint = .85 + .15*cos(GercTime*VesperDust.z + 5.*meshColor.r);
        finishLayer(meshColor.rgb*vec3(1.39,1.35,1.68)*glint, mist, VesperDust, 1.33);
        return;
    }
    if (meshUv.x < 9.) {
        float d = abs(meshUv.y-.5)*2.;
        if (meshUv.x>7.5) {
            finishLayer(meshColor.rgb*(1.42-.56*d),.87-.36*d,VesperHelix,1.35);
        } else if (meshUv.x>3.5) {
            vec2 q = abs(vec2(meshUv.x-4.5,meshUv.y-.5))*2.;
            float star = exp(-length(q)*4.8) + exp(-q.x*51.-q.y*3.4) + exp(-q.y*45.-q.x*3.9);
            float blink = .93+.07*cos(GercTime*VesperSpark.z);
            finishLayer(mix(vec3(.45,.57,1.),vec3(1.82,1.54,1.29),smoothstep(.08,.78,star))*blink,
                        min(1.,star),VesperSpark,1.76);
        } else {
            finishLayer(vec3(1.31,1.03,.91),.61*exp(-d*3.),VesperSpark,.68);
        }
        return;
    }

    bool echo = meshUv.x > 11.5;
    vec4 control = echo ? VesperEcho : VesperBase;
    float u = clamp(meshUv.x-(echo ? 12. : 10.),0.,1.);
    float az = meshUv.y;
    float angle = 6.2831853*az;
    float radius = .5-.5*cos(angle);
    float t = GercTime * control.z;
    // A physical distance along the stroke and a periodic cross-section. The cross flow bends
    // around the blade instead of mapping one column through its entire thickness.
    float s = arcLength / (echo ? 1.17 : 1.68);
    float wave = .065*sin(5.3*s-1.6*t+angle) + .045*cos(9.1*s+2.2*t-angle);
    vec2 uv = vec2(s + .12*sin(angle+1.4*t), az*3. + wave);
    float puff = texture(Sampler2,uv+vec2(-.37,-.11)*t).r;
    float noise = texture(Sampler3,uv+vec2(.46,.25)*t).r;
    float density = .67*puff + .33*noise;
    vec2 drift = vec2(echo ? .67 : -.92,.17)*t;
    vec3 whirl = texture(Sampler1,uv+drift+.085*vec2(noise,-puff)).rgb;
    vec3 veil = texture(Sampler1,vec2(.69*s+.17*cos(angle),2.*az-.58*wave)+vec2(.28,-.16)*t).rgb;
    float rolling = .56*whirl.g + .44*veil.g;
    float v = clamp(az+.009*(rolling-.5)+.004*(noise-.25),.001,.999);
    vec3 shape = echo ? texture(Sampler4,vec2(u,v)).rgb : texture(Sampler0,vec2(u,v)).rgb;
    float life = smoothstep(0.,.24,u)*(1.-smoothstep(.82,1.,u));
    float crest = shape.g;
    float breath = .5+.5*cos(3.1*s-3.8*t+.44*sin(5.*t));
    float depth = smoothstep(.17,.91,.77*rolling+.52*density);
    float outer = (1.-smoothstep(.936,.999,radius))*smoothstep(.12,.45,radius);
    float mist = life*exp(-abs(radius-.70)*5.3)*(.32+.68*depth)*outer;
    float lip = life*exp(-abs(radius-(.877+.021*sin(3.9*u+.4)+.007*(puff-.22)))*23.)*outer;
    // The highest value moves through the blade, rather than whitening the whole shell.
    float focus = exp(-pow(abs((u-.71-.11*sin(t*3.))/.19),2.));
    float ember = smoothstep(.76,.985,whirl.r+.48*veil.r)*life*outer;
    vec3 core = mix(vec3(.23,.41,.92),vec3(.34,.69,1.18),depth);
    vec3 nebula = mix(vec3(.20,.11,.44),vec3(.99,.33,.50),.15+.69*depth+.16*breath);
    vec3 c = mix(nebula,core,shape.b);
    float body = shape.r*(.28+.63*depth+.15*breath);
    float silk = life*exp(-abs(radius-(.886+.012*sin(3.9*u+.4)))*17.)*outer;
    float a = body+.149*mist+.22*lip+shape.r*.56*crest;
    a = max(a,silk*(.52+.08*depth));
    // Very different hue and opacity for the separated wake. No second white edge.
    if (echo) {
        c = mix(vec3(.17,.22,.71),vec3(.86,.43,1.1),.7*depth+.3*breath);
        c += vec3(.78,.41,.33)*ember;
        a = .73*body+.136*mist+.062*lip;
    } else {
        c += vec3(.88,.80,.99)*(1.08*crest+.19*whirl.r*(.25+density));
        c += vec3(.53,.71,1.12)*(.24*mist+.35*lip+.26*silk);
        c += vec3(.91,.42,.18)*focus*(.54*crest+.29*lip);
        c += vec3(1.13,.78,.53)*(.54*ember+.91*veil.b+.73*whirl.b);
    }
    // The two sides of a translucent section share one optical budget.
    float facing = .86+.14*sin(angle);
    float alpha = min(echo ? .25 : .69, a*facing*(.92+.08*breath));
    float hot = echo ? .53 : .14+.79*crest+.31*lip+.13*silk+.12*focus+.37*ember;
    finishLayer(c,alpha,control,hot);
}
