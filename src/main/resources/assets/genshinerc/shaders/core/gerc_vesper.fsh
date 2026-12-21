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
in vec2 patchCorner;
flat in vec2 patchWarp;
uniform float SurfaceOnly;
uniform vec4 VesperWisp;
uniform vec4 VesperNova;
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

// Invert a bilinear patch instead of interpolating two independent affine triangles.
// For the 00->11 split, min(s,t) is the triangle's 11 weight. The correction is zero
// along all four boundaries, so adjacent cells keep their common UVs.
vec3 surfaceCoordinates() {
    vec3 raw=vec3(meshUv,arcLength);
    vec2 a=dFdx(patchCorner), b=dFdy(patchCorner);
    vec3 dx=dFdx(raw),dy=dFdy(raw);
    float det=a.x*b.y-a.y*b.x;
    if (abs(det)<1.e-10 || dot(patchWarp,patchWarp)<1.e-10) return raw;
    vec2 st=clamp(patchCorner,0.,1.);
    vec2 p=st+patchWarp*min(st.x,st.y);
    vec2 q=st;
    for (int i=0;i<3;i++) {
        vec2 error=q+patchWarp*(q.x*q.y)-p;
        float jac=1.+dot(patchWarp,q.yx);
        if(jac<.12) return raw;
        q=clamp(q-error+patchWarp*(dot(error,q.yx)/jac),0.,1.);
    }
    vec2 f=q-st;
    return raw+(dx*(b.y*f.x-b.x*f.y)+dy*(a.x*f.y-a.y*f.x))/det;
}

void main() {
    vec3 coords=surfaceCoordinates();
    vec2 uv=coords.xy;
    float arc=coords.z;
    if (meshUv.x>37.5) {
        vec2 q=abs(vec2(meshUv.x-38.5,meshUv.y-.5))*2.;
        float k=exp(-5.9*q.y-3.0*q.x)+.51*exp(-dot(q,q)*7.);
        float star=.76+.24*cos(GercTime*VesperNova.z+3.*q.x);
        finishLayer(mix(vec3(.96,.43,.18),vec3(2.1,1.72,1.32),min(1.,k)),min(1.,k*star),VesperNova,2.6);
        return;
    }
    if (meshUv.x>35.5) {
        float u=clamp(meshUv.x-36.,0.,1.);
        float flash=.5+.5*cos(4.5*u-GercTime*VesperWisp.z+6.283185*meshUv.y);
        vec3 ice=mix(vec3(.26,.33,.86),vec3(.83,1.38,1.96),flash);
        finishLayer(ice,sin(3.141593*u)*(.24+.62*u),VesperWisp,1.89);
        return;
    }
    if (meshUv.x > 31.5) {
        bool wake=meshUv.x>33.5;
        float u=clamp(uv.x-(wake ? 34. : 32.),0.,1.);
        float phi=uv.y*6.2831853;
        float r=.5-.5*cos(phi);
        float side=smoothstep(-.38,.38,(2.*meshColor.r-1.)*sin(phi));
        float t=GercTime*1.06;
        float haze=texture(Sampler2,vec2(arc*.64-t*.47,2.*uv.y)).r;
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

    bool echo=meshUv.x>11.5;
    vec4 control=echo ? VesperEcho : VesperBase;
    float u=clamp(uv.x-(echo?12.:10.),0.,1.);
    float angle=uv.y*6.2831853;
    float r=.5-.5*cos(angle);
    float t=GercTime*control.z;
    float flank=(2.*meshColor.r-1.)*sin(angle);
    float nearSide=smoothstep(-.32,.32,flank);
    float incidence=smoothstep(.012,.38,meshColor.g);
    float life=smoothstep(0.,.245,u)*(1.-smoothstep(.79,1.,u));
    float inside=smoothstep(.06,.69,r);
    float outside=1.-smoothstep(.745,.993,r);
    float coverage=life*inside*outside;
    if (SurfaceOnly>.5) {
        if(echo) discard;
        fragColor=vec4(mix(vec3(.37,.085,.35),vec3(.47,.78,1.),r),coverage*meshColor.a*(.28+.53*nearSide));
        return;
    }
    // The shoulder sits well inside the real outer boundary so the fade has room even without bloom.
    float s=arc/(echo ? 1.34:1.82);
    vec2 flow=vec2(s-.43*t+.066*sin(angle+.69*t),uv.y*2.+.052*sin(s*4.-t));
    float puff=texture(Sampler2,flow*vec2(.82,1.)+vec2(.0,-.08)*t).r;
    float noise=texture(Sampler3,flow+vec2(.58,.13)*t).r;
    vec3 whirl=texture(Sampler1,flow+vec2(-.26,.17)*t+.07*vec2(noise,-puff)).rgb;
    vec3 mask=echo ? texture(Sampler4,vec2(u,uv.y)).rgb : texture(Sampler0,vec2(u,uv.y)).rgb;
    float cloud=smoothstep(.04,.88,.49*whirl.g+.32*puff+.19*noise);
    float pulse=.5+.5*cos(3.1*s-3.7*t);
    float drift=.018*sin(4.2*u+.33)+.009*(puff-.28);
    float shoulder=.771+drift;
    float d=r-shoulder;
    float coreWidth=.054+.014*pulse+min(.038,.28*fwidth(r));
    float narrow=exp(-d*d/(coreWidth*coreWidth));
    float scatter=exp(-d*d/.035);
    float tip=exp(-pow(abs((u-.71-.095*sin(t*3.))/.21),2.));
    float bed=(.24+.17*cloud+.034*pulse)*coverage+.097*mask.r*life*outside;
    if(echo) {
        vec3 wake=mix(vec3(.22,.19,.57),vec3(.87,.43,.83),.27+.51*cloud);
        finishLayer(wake,bed*(.075+.29*nearSide)*incidence,control,.49);
        return;
    }
    float grazing=1.-smoothstep(.02,.50,abs(2.*meshColor.r-1.));
    float lit=nearSide*(1.-.30*grazing)+.18*grazing;
    float rim=coverage*(.10+.90*lit)*(.40+.60*incidence);
    float a=bed*(.31+.54*nearSide)*(.22+.78*incidence)+rim*(.24*narrow+.12*scatter);
    vec3 violet=mix(vec3(.27,.16,.59),vec3(1.09,.34,.55),.27+.55*cloud);
    vec3 sky=mix(vec3(.16,.33,.80),vec3(.46,.65,1.1),cloud);
    vec3 c=mix(violet,sky,.74*smoothstep(.36,.84,r)+.21*mask.b);
    c+=vec3(.17,.081,.18)*whirl.r*coverage;
    c=mix(c,vec3(.56,.72,1.14),.54*scatter);
    c+=vec3(.47,.49,.64)*narrow+vec3(.21,.17,.34)*scatter;
    c+=vec3(.46,.24,.062)*tip*narrow;
    // Large HDR contrast only in the separate emission pass. No hard cutoff in the base pass.
    finishLayer(c,min(.61,a),control,.19+.68*narrow+.30*scatter+.10*tip);
}
