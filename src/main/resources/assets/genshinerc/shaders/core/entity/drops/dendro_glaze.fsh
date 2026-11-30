#version 150
in vec4 pigment; uniform vec4 ColorModulator; out vec4 fragColor; void main(){vec4 p=pigment*ColorModulator;
    if(p.a<0.008)discard; float l=dot(p.rgb,vec3(0.2126,0.7152,0.0722)); fragColor=vec4(mix(vec3(0.10,0.37,0.27),
            vec3(0.68,0.86,0.38),smoothstep(0.18,0.75,l)),p.a);}
