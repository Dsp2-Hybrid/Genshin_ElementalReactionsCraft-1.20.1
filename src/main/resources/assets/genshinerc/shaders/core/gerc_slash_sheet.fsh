#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform float GercTime;
uniform vec3 Root;
uniform vec3 Tip;
uniform vec3 Core;
uniform float Intensity;
uniform float Opacity;
uniform float Speed;
uniform float Detail;
uniform float Edge;
uniform float AstralMode;
in vec2 meshUv;
in vec4 meshColor;
out vec4 fragColor;

void main() {
    if(meshUv.x>1.5) {
        float d=abs(meshUv.y-.5)*2.;
        float energy;
        vec3 hue;
        if(meshUv.x>7.5) {
            float face=1.-abs(meshUv.y*2.-1.);
            fragColor=vec4(meshColor.rgb*(.78+.49*face),meshColor.a*(.41+.38*face));return;
        } else if(meshUv.x>5.5) {
            float u=meshUv.x-6., v=meshUv.y;
            vec3 flow=texture(Sampler1,vec2(fract(u-GercTime*.29),v*.47+.08)).rgb;
            float glimmer=exp(-abs(v-.42-.08*sin(10.*u-GercTime*2.))*41.);
            float edge=1.-smoothstep(.28,1.,d);
            energy=edge*(.39+.34*exp(-d*7.)+.12*glimmer+.16*flow.r);
            hue=mix(vec3(.36,.55,1.),vec3(.86,.43,.69),smoothstep(.39,.92,v));
            hue+=vec3(.58,.52,.45)*exp(-d*8.)+vec3(.23,.25,.32)*(glimmer+flow.r);
        } else if(meshUv.x>3.5) {
            vec2 q=abs(vec2(meshUv.x-4.5,meshUv.y-.5))*2.;
            energy=exp(-length(q)*5.)+.96*(exp(-q.x*51.-q.y*3.4)+exp(-q.y*45.-q.x*3.9));
            hue=mix(vec3(.43,.56,1.),vec3(1.48,1.31,1.11),smoothstep(.08,.75,energy));
        } else if(meshUv.x>2.5) {
            energy=.83*exp(-d*3.); hue=vec3(1.13,.97,.85);
        } else {
            energy=.58*exp(-d*3.)+.66*exp(-d*18.);
            hue=mix(vec3(.34,.44,.98),vec3(1.16,1.19,1.39),exp(-d*9.));
        }
        if(energy<.015)discard;
        fragColor=vec4(hue,min(1.,energy)*meshColor.a);return;
    }
    vec2 uv = clamp(meshUv, vec2(0.0005, 0.002), vec2(0.9995, 0.998));
    vec3 base = texture(Sampler0, uv).rgb;
    vec3 flow = texture(Sampler1, uv - vec2(GercTime * Speed, 0.0)).rgb;
    float filaments = flow.r * (0.8 + 0.2 * flow.g) + flow.b;
    vec3 color = mix(Root, Tip, base.b) + Core * (Edge * base.g + Detail * filaments);
    vec3 emission = color * Intensity;
    float rawOpacity = base.r * Opacity;
    if (AstralMode > 0.5) {
    vec2 coords=uv;
    float clockTime=GercTime;
    float u=clamp(coords.x,0.0,1.0), v=coords.y;
    float cut=smoothstep(.01,.39,u)*(1.0-smoothstep(.84,.999,u));
    float noiseA=texture(Sampler1,vec2(fract(u*.91-clockTime*.19),v*.75+.07)).g;
    float noiseB=texture(Sampler1,vec2(fract(u*2.4+clockTime*.27),v*.53+.14)).g;
    // A crescent with a dissolving inner boundary and detached constellation segments.
    float envelope=smoothstep(.002,.22,u)*(1.-smoothstep(.82,.999,u));
    float center=.285+.038*sin(u*6.28+clockTime*.67);
    float width=.25+.83*envelope*(.78+.22*sin(u*9.-clockTime*1.24));
    float y=(v-center)/width;
    vec2 p=vec2(u*6.-clockTime*.68,y*13.+noiseB*.84);
    float nebula=0.;
    for(int i=0;i<4;i++) {
        vec2 b=floor(p),q=fract(p);q=q*q*(3.-2.*q);
        vec4 h=fract(sin(dot(b,vec2(31.43,75.61))+vec4(0.,31.43,75.61,107.04))*23521.12);
        nebula+=mix(mix(h.x,h.y,q.x),mix(h.z,h.w,q.x),q.y)*(.53*exp2(-float(i)));
        p=p*2.08+vec2(.7,clockTime*.28);
    }
    float aa=clamp(fwidth(y),.001,.024);
    float rim=(1.-smoothstep(.001,.007+aa,abs(y)))*(.48+.5*noiseA);
    float cloud=smoothstep(.08,.75,nebula)*exp(-abs(y-.08)*7.);
    float inner=y-.15+.17*(nebula-.5);
    float rose=exp(-abs(inner)*14.)*smoothstep(.24,.68,noiseB);
    float silk=exp(-abs(inner+.041*sin(13.*u-clockTime*2.))*88.)*smoothstep(.32,.73,nebula);
    vec2 grid=vec2(u*68.-clockTime*.8,y*35.);
    vec2 id=floor(grid);float seed=fract(sin(dot(id,vec2(71.4,17.8)))*12323.21);
    vec2 point=fract(grid)-.5+.27*cos(seed*vec2(23.,46.));
    float dust=exp(-length(point)*10.)*smoothstep(.65,.93,seed)*exp(-abs(y-.08)*6.);
    float f=u*9.;float k=floor(f);float t=fract(f);
    float farY=v-.17-.066*mix(sin(k*2.38),sin((k+1.)*2.38),t);
    float link=(1.-smoothstep(.0008,.002+clamp(fwidth(farY),.0006,.012),abs(farY)))*step(.1,cos(k*2.35));
    float n=floor(f+.5);vec2 g=vec2((f-n)*.46,v-.17-.066*sin(n*2.38));
    float flash=(.58+.42*sin(n*7.2-clockTime*4.))*(exp(-length(g)*66.)+exp(-abs(g.x)*460.-abs(g.y)*42.)+exp(-abs(g.y)*500.-abs(g.x)*31.));
    vec3 mist=vec3(.15,.29,.75)*cloud+vec3(.49,.125,.24)*rose+vec3(.42,.37,.78)*silk;
    vec3 edgeColor=vec3(.43,.55,1.)*exp(-abs(y)*22.)+vec3(1.01,1.02,1.18)*rim;
    float feather=smoothstep(.0,.085,v)*(1.-smoothstep(.53,.83,v));
    emission=mist+edgeColor+vec3(1.,.87,.73)*(.54*link+2.7*flash+1.75*dust);
    float coverage=feather*envelope*clamp(.64*cloud+.36*rose+.42*silk+.83*rim+.6*link+flash+dust+.27*exp(-abs(y)*19.),0.,1.);
    fragColor=vec4(emission*meshColor.rgb,coverage*meshColor.a*Opacity);
    } else fragColor=vec4(emission*meshColor.rgb,rawOpacity*meshColor.a);
    if(fragColor.a<.012) discard;
}
