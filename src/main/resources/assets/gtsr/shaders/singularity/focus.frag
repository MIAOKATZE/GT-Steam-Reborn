#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.
uniform vec3 phase;
uniform vec3 nodeTint;
varying vec2 tex;
varying float intensity;
varying float shape;
void main(){
  vec3 ice=clamp(nodeTint*vec3(1.15,1.316667,1.168832),0.,1.);
  if (shape<.5) {
    float r=length(tex);
    if (r>1.) discard;
    float edge=.47+.035*phase.z;
    float rim=exp(-abs(r-edge)*37.);
    float halo=exp(-max(r-edge,0.)*7.8);
    float crescent=.36+.64*max(0.,dot(tex/max(.001,r),normalize(vec2(-.42,.91))));
    float glass=1.-smoothstep(edge-.018,edge+.014,r);
    float chord=exp(-abs(tex.y+.19*tex.x-.05)*56.)*exp(-abs(tex.x)*3.);
    vec3 tint=mix(vec3(.23,.44,.61),vec3(.86,.96,1.),crescent);
    vec3 rgb=mix(ice*.58,vec3(.023,.052,.085),glass)+rim*tint*(.8+.45*phase.z)
             +chord*(.14+.76*phase.z)*ice;
    float alpha=max(glass*.94,clamp(rim*.94+halo*(.13+.19*phase.x),0.,1.))*(1.-smoothstep(.80,1.,r));
    gl_FragColor=vec4(rgb,alpha);
  } else {
    float line=1.-smoothstep(.04,1.,abs(tex.y));
    vec3 tint=shape<1.5?ice:vec3(.80,.94,1.);
    gl_FragColor=vec4(mix(tint,vec3(1.),.45*line),line*intensity);
  }
}
