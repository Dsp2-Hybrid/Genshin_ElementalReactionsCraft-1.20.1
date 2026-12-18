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
    // Soft veil and a dense, asymmetric leading edge; noise advects independently.
    float ridge=.247+.015*sin(u*8.0-clockTime*1.4);
    float d=(v-ridge)/(.22+1.19*sqrt(cut));
    float n=0.0;
    vec2 pos=vec2(u*5.7-clockTime*.85,d*9.0+noiseA*1.3);
    for(int octave=0;octave<3;octave++) {
        vec2 ip=floor(pos), q=fract(pos);q=q*q*(3.0-2.0*q);
        vec4 h=fract(sin(dot(ip,vec2(37.1,137.7))+vec4(0.,37.1,137.7,174.8))*12441.37);
        n+=mix(mix(h.x,h.y,q.x),mix(h.z,h.w,q.x),q.y)*(.57*exp2(-float(octave)));
        pos=pos*2.13+vec2(.31,clockTime*.13);
    }
    float fogD=d+.101*(n-.5)+.043*(noiseB-.5);
    float spine=exp(-abs(d)*102.0);
    float aura=exp(-abs(d)*17.0);
    float fog=exp(-abs(fogD-.13)*5.7)*smoothstep(.14,.83,n+.12*noiseB);
    float rose=exp(-abs(fogD-.19)*10.0)*smoothstep(.28,.8,noiseA+.22*n);
    float stream=0.;
    for(int i=0;i<3;i++) {
        float k=float(i);
        float lane=fogD-.055-.071*k-.034*sin(9.*u+2.8*k-clockTime*1.6);
        stream+=exp(-abs(lane)*92.)*smoothstep(.41,.94,n+.37*sin(13.*u+3.*k-clockTime*2.));
    }
    vec2 grid=vec2(u*46.-clockTime*.75,fogD*27.);
    vec2 cell=floor(grid);float seed=fract(sin(dot(cell,vec2(41.31,17.53)))*3718.52);
    vec2 point=fract(grid)-.5+.35*vec2(sin(seed*24.),cos(seed*19.));
    float dust=exp(-length(point*vec2(.63,1.))*13.)*smoothstep(.64,.94,seed)*exp(-abs(fogD-.10)*5.);
    float idx=floor(u*5.);
    vec2 g=vec2((fract(u*5.)-.5-.19*sin(idx*21.))*.71,d+.067+.068*sin(idx*8.6));
    float star=(.62+.38*cos(clockTime*4.4+idx*3.4))*(exp(-length(g)*51.)+exp(-abs(g.x)*355.-abs(g.y)*38.)+exp(-abs(g.y)*340.-abs(g.x)*39.));
    emission=vec3(.22,.31,.88)*fog+vec3(.88,.31,.46)*rose+vec3(.33,.53,.97)*aura
            +vec3(1.27,1.26,1.39)*spine+vec3(.59,.49,.92)*stream+vec3(1.9,1.64,1.34)*(star+dust);
    float coverage=cut*clamp(.78*spine+.42*aura+.72*fog+.33*rose+.42*stream+star+1.5*dust,0.,1.);
    fragColor=vec4(emission*meshColor.rgb,coverage*meshColor.a*Opacity);
    } else fragColor=vec4(emission*meshColor.rgb,rawOpacity*meshColor.a);
    if(fragColor.a<.012) discard;
}
