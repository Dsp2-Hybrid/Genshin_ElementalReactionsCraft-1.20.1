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
uniform vec4 VesperCrescent;
uniform vec4 VesperPrism;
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
    if (meshUv.x > 31.5) {
        bool wake=meshUv.x>33.5;
        float u=clamp(meshUv.x-(wake ? 34. : 32.),0.,1.);
        float phi=meshUv.y*6.2831853;
        float r=.5-.5*cos(phi);
        float side=smoothstep(-.38,.38,(2.*meshColor.r-1.)*sin(phi));
        float t=GercTime*1.06;
        float haze=texture(Sampler2,vec2(arcLength*.64-t*.47,2.*meshUv.y)).r;
        float life=smoothstep(0.,.22,u)*(1.-smoothstep(.78,1.,u));
        float soft=smoothstep(.18,.76,r)*(1.-smoothstep(.83,.999,r));
        float ridge=exp(-pow(abs(r-.827)/(.087+.02*haze),2.));
        float a=life*soft*(.22+.19*haze+.28*ridge)*(.41+.56*side);
        vec3 flame=mix(vec3(.76,.12,.035),vec3(1.69,.72,.16),.24*haze+.76*ridge);
        finishLayer(flame,wake ? a*.46 : a,vec4(1.),wake ? .46 : .51+.69*ridge);
        return;
    }
    if (meshUv.x > 29.5) {
        vec2 q=abs(meshUv-vec2(30.5,.5))*2.;
        float flash=exp(-dot(q,q)*17.)+.25*exp(-q.x*32.-q.y*4.);
        finishLayer(vec3(1.92,1.43,.94),flash*(.84+.16*cos(GercTime*VesperStreak.z)),VesperStreak,2.1);
        return;
    }
    if (meshUv.x > 27.5) {
        float u=clamp(meshUv.x-28.,0.,1.);
        float edge=sin(3.141593*u);
        float pulse=.5+.5*cos(5.2*u-GercTime*VesperCrescent.z+6.2831853*meshUv.y);
        vec3 light=mix(vec3(.45,.53,1.26),vec3(1.64,1.27,.88),pulse*pulse);
        finishLayer(light,edge*(.46+.36*pulse),VesperCrescent,1.82);
        return;
    }
    if (meshUv.x > 25.5) {
        float u=meshUv.x-26.;
        float facet=meshColor.r*(.83+.17*cos(4.*u+GercTime*VesperPrism.z));
        vec3 light=mix(vec3(.23,.13,.61),vec3(1.36,1.49,1.86),facet);
        finishLayer(light,.41+.36*facet,VesperPrism,1.96);
        return;
    }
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
            finishLayer(vec3(1.31,1.03,.91),.51*exp(-d*3.),VesperSpark,.68);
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
    float wave=.045*sin(4.6*s-1.4*t+angle)+.039*cos(7.2*s+1.7*t-angle);
    vec2 uv=vec2(s+.09*sin(angle+1.4*t),az*2.+wave);
    float puff=texture(Sampler2,uv+vec2(-.33,-.08)*t).r;
    float noise=texture(Sampler3,uv+vec2(.39,.17)*t).r;
    vec3 whirl=texture(Sampler1,uv+vec2(echo ? .67 : -.92,.17)*t+.068*vec2(noise,-puff)).rgb;
    float cloud=smoothstep(.06,.88,.44*whirl.g+.36*puff+.20*noise);
    vec3 shape=echo ? texture(Sampler4,vec2(u,az)).rgb : texture(Sampler0,vec2(u,az)).rgb;
    float life=smoothstep(0.,.26,u)*(1.-smoothstep(.78,1.,u));
    float aa=min(.075,fwidth(radius)*.68);
    float facing=smoothstep(-.36,.36,(2.*meshColor.r-1.)*sin(angle));
    float grazing=1.-smoothstep(.04,.54,abs(2.*meshColor.r-1.));
    float feather=smoothstep(.17,.62,radius)*(1.-smoothstep(.861-aa,.997,radius));
    float breath=.5+.5*cos(2.45*s-3.2*t);
    float fill=life*feather*(.23+.13*cloud+.046*breath);
    float bed=fill+shape.r*(.17+.11*cloud);
    if (echo) {
        vec3 wake=mix(vec3(.17,.19,.53),vec3(.75,.34,.84),.27+.54*cloud);
        finishLayer(wake,bed*(.17+.25*facing),control,.47);
        return;
    }
    // One broad, filtered luminous ridge. Only the near flank carries full energy.
    // Turbulence modulates the translucent nebula, never cuts grooves into the ridge.
    float width=.079+.012*breath+aa;
    float x=(radius-(.849+.018*sin(4.*u+.34)+.008*(puff-.3)))/width;
    float ridge=exp(-x*x)*life*feather;
    float focus=exp(-pow(abs((u-.68-.095*sin(3.*t))/.23),2.));
    float crest=ridge*(.11+.89*facing+.24*grazing);
    vec3 dusk=mix(vec3(.25,.11,.48),vec3(.91,.32,.52),.15+.65*cloud);
    vec3 blue=mix(vec3(.19,.34,.80),vec3(.43,.69,1.05),cloud);
    vec3 color=mix(dusk,blue,smoothstep(.49,.89,radius)*.76+.23*shape.b);
    color+=vec3(.19,.13,.25)*whirl.r*feather+vec3(.13,.052,.094)*cloud*feather;
    color=mix(color,vec3(.48,.65,1.),crest*.80);
    color+=vec3(.79,.76,.91)*crest+vec3(.36,.18,.05)*crest*focus;
    float alpha=bed*(.49+.52*facing)+.33*crest;
    finishLayer(color,min(.73,alpha),control,.23+.76*crest+.14*focus);
}
