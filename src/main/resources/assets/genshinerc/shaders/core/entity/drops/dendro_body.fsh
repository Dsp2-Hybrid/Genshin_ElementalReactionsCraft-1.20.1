#version 150
in vec4 pigment; uniform vec4 ColorModulator; out vec4 fragColor; void main(){vec4 p=pigment*ColorModulator;
    if(p.a<0.008)discard; float l=dot(p.rgb,vec3(0.2126,0.7152,0.0722));
    vec3 shade=p.rgb*vec3(0.84,0.97,0.80)+vec3(0.025,0.041,0.019)*smoothstep(0.16,0.80,l); fragColor=vec4(shade,p.a);}
