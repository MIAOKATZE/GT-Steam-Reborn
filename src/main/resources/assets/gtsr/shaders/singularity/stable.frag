#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.

uniform mat4 vp;
uniform vec3 center,eye,camR,camU,boreR,tint,accent;
uniform float radius,seconds,period,reach,mount,tilt,seed,stableLock,strength,level,viewHeight,grainBudget;
uniform int fieldForm,nearHalf,lanes;
uniform bool dustBed;
const float tau=6.283185307;
float safeClamp(float v){return (v>=0.0&&v<=1.0)?v:((v>1.0)?1.0:0.0);}
vec3 safeClamp3(vec3 v){return vec3(safeClamp(v.x),safeClamp(v.y),safeClamp(v.z));}
vec4 safeOut(vec3 rgb,float a){return vec4(safeClamp3(rgb),safeClamp(a));}
vec3 local(vec3 p){return boreR*p.x+vec3(0.,1.,0.)*p.y+cross(boreR,vec3(0.,1.,0.))*p.z;}
float hash1(float n){return fract(sin(mod(n,251.)*71.371+1.713)*17831.413);}
float outerRadius(){
  return fieldForm==0?min(reach,.81*min(mount,reach)+.73*max(0.,reach-mount))*(1.-.025*stableLock):reach;
}
mat3 beltAxes(){
  float pitch=fieldForm==0?-.53:fieldForm==2?-.39:
    fieldForm==3?clamp(tilt-.54,-1.25,1.25):fieldForm==4?-tilt:tilt;
  // A single plane passes through the nucleus. Its inclination belongs to the node.
  vec3 a=normalize(local(vec3(1.,fieldForm==0?.065:0.,0.)));
  vec3 normal=normalize(cross(a,local(vec3(0.,sin(pitch),cos(pitch)))));
  return mat3(a,cross(normal,a),normal);
}
float hotspot(){return .48+mod(seed*.083,tau)+.14*sin(tau*mod(seconds,period)/period);}

varying vec2 uv;
varying vec3 ray,localRay;
varying vec3 localEye,grainPos;
varying vec4 grainLight;
varying float contact;
varying float bed;

vec2 chord(vec3 o,vec3 d){
  float dd=dot(d,d),mid=-dot(o,d)/dd;
  vec3 closest=o+d*mid;
  float span=sqrt(max(0.,1.-dot(closest,closest))/dd);
  return vec2(mid-span,mid+span);
}

float hash(vec3 p){p=fract(p*.1031);p+=dot(p,p.yzx+33.33);return fract((p.x+p.y)*p.z);}
float noise(vec3 p){
  vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
  return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
    mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x),f.y),f.z);
}

uniform float fogAngle;
// Density, grain heat response, tint mix and scattering travel with the same parcel of dust.
vec4 fogParcel(float a,float lr,float z,float shoulder){
  float twist=a+1.74*lr;
  vec2 warp=vec2(cos(twist),sin(twist));
  float slow=.4*sin(a);
  vec2 drift=vec2(cos(slow),sin(slow));
  float eddy=noise(vec3(warp*3.2+.52*drift,3.8*lr+.42*z));
  float grit=noise(vec3(warp*8.2+.67*drift,13.*lr+2.6*eddy+1.2*z));
  float fines=noise(vec3(warp*21.3+.77*drift,44.*lr+3.8*grit+1.6*z));
  float lane=.5+.5*cos(2.*a+4.7*lr+.94*eddy);
  float density=(.21+.61*lane+.43*eddy)*(.23+.65*grit+.56*fines);
  float glow=.5+.5*cos(2.*a+2.6*lr+1.4*eddy);
  return vec4(density,.35+.54*grit+.50*fines,.12+.37*grit+.30*fines,
    (.68+.42*lane)*(1.+shoulder*(.26+.67*glow)));
}
vec4 orbitingFog(float a,float r,float z,float shoulder){
  float lr=log(1.+r);
  // Overlap two orbiting flows. Each keeps its shape even after hours of differential motion.
  float outerWeight=smoothstep(2.6,6.2,r);
  if(outerWeight>=1.)return fogParcel(a-fogAngle,lr,z,shoulder);
  vec4 inner=fogParcel(a-2.*fogAngle,lr,z,shoulder);
  if(outerWeight<=0.)return inner;
  vec4 outer=fogParcel(a-fogAngle,lr,z,shoulder);
  float density=mix(inner.x,outer.x,outerWeight);
  // In the overlap the denser stream supplies more of the scattered light.
  return vec4(density,mix(inner.yzw,outer.yzw,outerWeight*outer.x/max(density,1e-5)));
}
vec4 dustLayer(vec3 p,float outer){
  float r=length(p.xy),rn=r/outer;
  float edge=smoothstep(1.04,1.35,r)*(1.-smoothstep(.46,1.,rn));
  if(edge<.003)return vec4(0.);
  float a=atan(p.y,p.x);
  float height=min(max(.36,.14*outer),.32+.085*r);
  float z=p.z/height-.17*sin(a+.4)*rn;
  float shoulder=smoothstep(1.6,3.8,r)*(1.-smoothstep(.48,1.,rn));
  vec4 parcel=orbitingFog(a,r,z,shoulder);
  float column=parcel.x*edge*exp(-1.65*z*z);
  column*=.74/(height*pow(1.+.16*max(0.,r-2.),1.26));
  float approach=cos(a-hotspot());
  float inner=exp(-1.7*max(0.,r-1.18));
  float hot=inner*(.17+.83*smoothstep(-.38,.94,approach))*parcel.y;
  float side=.60+.40*cos(a-.72);
  float face=.71+.29*(2./(1.+exp(2.*z))-1.);
  vec3 cold=mix(tint*.20,accent*.85,parcel.z)*(.53+.55*side)*parcel.w*face;
  vec3 embers=mix(vec3(.71,.22,.08),vec3(1.,.83,.58),smoothstep(.24,.84,hot));
  return vec4(mix(cold,embers,smoothstep(.09,.72,hot)),column);
}

void main(){
  if(bed<.5){
    float d=dot(uv,uv);if(d>=1.)discard;
    vec3 look=cross(camR,camU);
    if((nearHalf==1)!=(dot(grainPos,look)>=0.))discard;
    vec3 fromEye=center+grainPos-eye;
    vec2 core=chord((eye-center)/radius,fromEye/radius);
    if(core.y>core.x && core.x>0. && core.x<.999)discard;
    float heat=grainLight.x,ember=grainLight.y;
    vec3 cool=mix(tint,accent,.17+.48*grainLight.w)*(.62+.36*grainLight.w);
    vec3 warm=mix(vec3(1.,.40,.15),vec3(1.,.89,.65),smoothstep(.46,.97,heat));
    vec3 color=mix(cool,warm,smoothstep(.07,.86,ember));
    float tip=uv.y+.23*uv.x*(grainLight.w-.5);
    float fleck=pow(abs((uv.x-.23*heat)/(1.-.28*heat)),1.55)+tip*tip;
    float cover=1.-smoothstep(.045,1.,fleck);
    float wake=heat*(1.-smoothstep(-.79,.20,uv.x))*exp(-3.8*tip*tip)*(1.-d);
    cover=max(cover,.48*wake);
    color=mix(color,vec3(1.,.36,.11),wake*.72);
    if(contact>0.){
      color=mix(vec3(1.,.47,.18),vec3(1.,.94,.73),cover);
      cover*=contact*.87;
    }
    float alpha=cover*grainLight.z*min(1.,strength)*level*(.76+.24*ember);
    gl_FragColor=safeOut(color*alpha*(1.+.33*heat),alpha);
    gl_FragDepth=gl_FragCoord.z;return;
  }
  float outer=outerRadius()/radius;
  vec3 invSize=1./vec3(outer,outer,max(.41,.145*outer));
  vec2 hit=chord(localEye*invSize,localRay*invSize);
  float middle=(vp*vec4(center,1.)).w;
  float lo=max(.081,hit.x),hi=hit.y;
  if(nearHalf==0)lo=max(lo,middle);
  else{
    hi=min(hi,middle);
    vec2 core=chord(localEye,localRay);
    if(core.y>core.x && core.x>0.)hi=min(hi,core.x);
  }
  // Fit the integration interval to the local scale height even on an enlarged field.
  if(abs(localRay.z)>.015){
    float plane=-localEye.z/localRay.z;
    float r=length((localEye+localRay*clamp(plane,lo,max(lo,hi))).xy);
    float span=(.62+.17*r)/abs(localRay.z);
    lo=max(lo,plane-span);hi=min(hi,plane+span);
  }
  if(hi<=lo)discard;
  const int samples=4;
  float stepSize=(hi-lo)/float(samples);
  float trans=1.;vec3 light=vec3(0.);
  for(int i=0;i<samples;i++){
    vec3 p=localEye+localRay*(lo+(float(i)+.5)*stepSize);
    vec4 m=dustLayer(p,outer);
    float absorb=1.-exp(-stepSize*length(localRay)*strength*m.a*1.70);
    light+=trans*absorb*m.rgb;trans*=1.-absorb;
  }
  if((1.-trans)*level<.0015)discard;
  vec4 clip=vp*vec4(eye+ray*mix(lo,hi,.28),1.);
  gl_FragDepth=abs(clip.w)>1e-6?clamp(.5+.5*clip.z/clip.w,0.,1.):gl_FragCoord.z;
  gl_FragColor=safeOut(light*level,(1.-trans)*level);
}
