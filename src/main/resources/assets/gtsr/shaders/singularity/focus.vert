#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.
int imod(int a,int b){return a-(a/b)*b;}
uniform mat4 vp;
uniform vec3 center, camRight, camUp, boreRight, phase;
uniform float coreScale;
uniform float aperture,extension;
uniform bool drawCore;
varying vec2 tex;
varying float intensity;
varying float shape;
const float pi=3.14159265;
vec3 lens(vec2 xy,float depth) {
  vec3 up=vec3(0.,1.,0.);
  return center+(boreRight*xy.x+up*xy.y+cross(boreRight,up)*depth)*aperture;
}
vec3 filament(float u,float sector,float side,float strand) {
  // Leave the bore contacts at their authored radius; continue the same strand beyond its seat.
  float outside=0.;
  if(extension>0.){
    outside=clamp(1.-u/.32,0.,1.);
    u=max(0.,(u-.32)/.68);
  }
  float bend=sin(pi*u);
  float radius=mix(13.9,1.35+.8*(1.-phase.y),u);
  float angle=(.25+.5*sector)*pi+side*(.42*bend+.55*(1.-phase.y)*u)
              +strand*.036*bend;
  float z=side*(3.1*(1.-u)+2.4*bend*(1.-.38*phase.y));
  return lens(vec2(cos(angle),sin(angle))*radius*(1.+outside*extension),z*(1.+.25*outside*extension));
}
vec3 wavefront(float u,float sector,float side) {
  float radius=mix(12.7,1.85,phase.y);
  float a=(.25+sector*.5)*pi + (u-.5)*(.76+.25*phase.y) + side*.23*(1.-phase.y);
  return lens(vec2(cos(a),sin(a))*radius,side*(4.3*(1.-phase.y)+.12));
}
void main(){
  vec2 v=gl_Vertex.xy; tex=v; intensity=1.;
  if(drawCore) {
    shape=0.;
    gl_Position=vp*vec4(center+(camRight*v.x+camUp*v.y)*(3.4+.42*phase.z)*coreScale,1.);
    return;
  }
  int id=int(gl_Vertex.z), path=id/20, segment=imod(id,20);
  float u0=float(segment)/20., u1=float(segment+1)/20.;
  float u=mix(u0,u1,v.x*.5+.5), width;
  vec3 a,b;
  if (path<24) {
    shape=1.;
    float sector=float(path/6), side=float(imod(path/3,2))*2.-1., strand=float(imod(path,3))-1.;
    a=filament(u0,sector,side,strand); b=filament(u1,sector,side,strand);
    float packet=exp(-pow((u-phase.y)*5.8,2.));
    intensity=phase.x*(.17+.77*packet+.19*phase.z)*(1.-.30*abs(strand));
    width=(.082+.086*packet)*(1.-.3*abs(strand));
  } else if (path<32) {
    shape=2.;
    int k=path-24; float sector=float(k/2), side=float(imod(k,2))*2.-1.;
    a=wavefront(u0,sector,side); b=wavefront(u1,sector,side);
    intensity=phase.x*(.24+.65*phase.y)*(1.-pow(abs(2.*u-1.),3.));
    width=.10+.06*phase.z;
  } else {
    shape=3.;
    float side=float(id-640)*2.-1.;
    a=lens(vec2(0.),0.); b=lens(vec2(0.),side*(3.+5.8*phase.z));
    intensity=phase.z*(1.-(.5+.5*v.x)); width=.19+.18*phase.z;
  }
  vec3 normal=cross(b-a,cross(camRight,camUp));
  normal=length(normal)>.00001?normalize(normal):camRight;
  gl_Position=vp*vec4(mix(a,b,.5+.5*v.x)+v.y*width*normal*clamp(aperture,.31,1.25),1.);
}
