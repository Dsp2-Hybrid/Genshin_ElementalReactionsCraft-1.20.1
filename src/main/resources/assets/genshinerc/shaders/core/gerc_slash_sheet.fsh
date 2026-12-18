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
    if (Tip.b > Tip.r && Root.r > Root.g && Root.b > Root.g) {
    vec2 bladeUV = uv;
    float u = bladeUV.x, v = bladeUV.y, time = GercTime;
    float envelope = smoothstep(.025,.22,u)*(1.0-smoothstep(.85,.99,u));
    float cell = floor(u*7.0);
    float f = fract(u*7.0);
    float a0 = .16 + .041*sin(cell*4.37);
    float a1 = .16 + .041*sin((cell+1.0)*4.37);
    float delta = v-mix(a0,a1,f);
    float wire = 1.0-smoothstep(.001,.0025+fwidth(delta),abs(delta));
    float idx = floor(u*7.0+.5);
    vec2 g = vec2((u-idx/7.0)*3.8,v-.16-.041*sin(idx*4.37));
    float pulse = .58+.42*cos(5.0*time-2.3*idx);
    float star = exp(-length(g)*92.0)+pulse*(exp(-abs(g.x)*400.0-abs(g.y)*37.0)+exp(-abs(g.y)*370.0-abs(g.x)*49.0));
    float drift = v-.285-.028*sin(u*19.0-time*3.0)-.022*flow.r;
    float wisp = exp(-abs(drift)*85.0)*(.45+.4*sin(u*24.0-time*5.0));
    emission = emission*.84+envelope*(vec3(.92,.82,.65)*wire+vec3(1.62,1.8,2.2)*star+vec3(.44,.25,.96)*wisp);
    float opacity = clamp(rawOpacity+envelope*(.48*wire+star+.37*wisp),0.0,1.0);
        fragColor = vec4(emission * meshColor.rgb, opacity * meshColor.a);
    } else fragColor = vec4(emission * meshColor.rgb, rawOpacity * meshColor.a);
}
