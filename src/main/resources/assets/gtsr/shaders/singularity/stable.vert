#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.

int imod(int a,int b){return a-(a/b)*b;}
uniform mat4 vp;
uniform vec3 center,eye,camR,camU,boreR,tint,accent;
uniform float radius,seconds,period,reach,mount,tilt,seed,stableLock,strength,level,viewHeight,grainBudget;
uniform int fieldForm,nearHalf,lanes;
uniform bool dustBed;
const float tau=6.283185307;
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


void orbit(float i,out vec3 pos,out vec3 tangent,out float heat,out float ember,out float grain){
  float id=i+mod(seed,251.)*1.41+float(fieldForm)*9.;
  float family=floor(i/3.)*3.+mod(seed,251.)*1.41+float(fieldForm)*9.;
  float group=mod(floor(i/3.),3.)<1.?.92:0.;
  float h=hash1(id+1.),j=mix(hash1(id+12.),hash1(family+12.),group),k=mix(hash1(id+39.),hash1(family+39.),group);
  float outer=outerRadius()/radius;
  bool grazer=mod(i,5.)<2.;
  float apo=grazer?mix(1.68,min(outer,5.4),j):mix(1.52,outer,pow(j,.78));
  apo=clamp(apo,1.08,max(1.08,outer));
  float peri=grazer?min(apo,1.065+.26*h):min(apo,max(1.19,apo*(.53+.42*h)));
  float a=.5*(apo+peri),ecc=(apo-peri)/(apo+peri);
  float rate=clamp(2.35/pow(a,.90),.14,1.63);
  float start=mix(hash1(id+77.),hash1(family+77.),group);
  float mean=tau*fract(start+seconds*rate/period);
  float E=mean+ecc*sin(mean);
  E-=(E-ecc*sin(E)-mean)/(1.-ecc*cos(E));
  E-=(E-ecc*sin(E)-mean)/(1.-ecc*cos(E));
  float omega=grazer?hotspot()+1.08*(k-.5)+(mod(i,7.)<1.?2.8:0.):tau*k;
  float cs=cos(omega),sn=sin(omega),b=a*sqrt(1.-ecc*ecc);
  vec2 plane=mat2(cs,sn,-sn,cs)*vec2(a*(cos(E)-ecc),b*sin(E));
  vec2 velocity=mat2(cs,sn,-sn,cs)*vec2(-a*sin(E),b*cos(E));
  float thickness=fieldForm==2?.21:fieldForm==3?.29:.092;
  float inclination=(hash1(id+29.)-.5)*2.*thickness;
  float lane=fieldForm==1?.13*(mod(i,float(lanes))-.5*float(lanes-1)):0.;
  float latitude=inclination*(plane.x*sin(k*6.)+plane.y*cos(k*6.))+lane*plane.y;
  mat3 basis=beltAxes();
  pos=basis*vec3(plane,latitude)*radius;
  tangent=normalize(basis*vec3(velocity,inclination*(velocity.x*sin(k*6.)+velocity.y*cos(k*6.))+lane*velocity.y));
  float gap=length(pos)/radius-1.;
  heat=1.-smoothstep(.065,.52,gap);
  float earlier=a*(1.-ecc*cos(E-.47));
  ember=max(heat,.76*(1.-smoothstep(1.07,1.55,earlier))*smoothstep(-.20,.45,sin(E)));
  grain=radius*(.006+.021*pow(hash1(id+18.),2.6))*(.90+.29*sqrt(a))*(1.+.36*heat);
}

varying vec2 uv;
varying vec3 ray,localRay;
varying vec3 localEye,grainPos;
varying vec4 grainLight;
varying float contact;
varying float bed;
vec2 bounds(float c,float w,vec3 dc,vec3 dw){
  float a=w*w-dot(dw,dw),b=c*w-dot(dc,dw);
  float spread=sqrt(max(0.,b*b-a*(c*c-dot(dc,dc))));
  return clamp((b+vec2(-spread,spread))/a,-1.,1.);
}
void main(){
  uv=gl_Vertex.xy;
  vec3 look=cross(camR,camU);
  bed=dustBed && int(gl_Vertex.z)==0?1.:0.;
  contact=0.;
  if(bed<.5){
    int index=int(gl_Vertex.z)-(dustBed?1:0),n=int(ceil(grainBudget));
    bool atRim=index>=n;
    int slot=index-n;
    float i=float(atRim?(slot/2)*5+imod(slot,2):index),heat,ember,grain;
    if(outerRadius()<=1.065*radius){gl_Position=vec4(2.,2.,0.,1.);return;}
    vec3 tangent;orbit(i,grainPos,tangent,heat,ember,grain);
    if(atRim){
      contact=1.-smoothstep(.07,.255,length(grainPos)/radius-1.);
      if(contact<.04){gl_Position=vec4(2.,2.,0.,1.);return;}
      grainPos=normalize(grainPos)*radius*1.036;
      grain=radius*(.033+.029*contact);
    }
    vec3 target=center+grainPos,front=normalize(eye-target),across=cross(front,tangent);
    across=length(across)<.001?camU:normalize(across);
    vec3 along=normalize(cross(across,front));
    float w=(vp*vec4(target,1.)).w;
    float pixelSize=2.*max(.08,w)/(viewHeight*length(vec3(vp[0].y,vp[1].y,vp[2].y)));
    float width=max(grain,(.93+.16*heat)*pixelSize);
    grainLight=vec4(heat,ember,clamp(grain/width,.51,1.)*clamp(grainBudget-i,0.,1.),hash1(i+seed));
    vec3 offset=width*(along*uv.x*(1.22+1.60*heat+.27*grainLight.w)+across*uv.y);
    gl_Position=vp*vec4(target+offset,1.);
    return;
  }
  mat3 axes=beltAxes();float R=outerRadius();
  vec3 size=vec3(R,R,max(.41*radius,.145*R));
  vec4 c=vp*vec4(center,1.),x=vp*vec4(axes[0]*size.x,0.),y=vp*vec4(axes[1]*size.y,0.),z=vp*vec4(axes[2]*size.z,0.);
  vec3 dw=vec3(x.w,y.w,z.w);
  vec2 bx=vec2(-1.,1.),by=bx;
  if(c.w>length(dw)+.081){
    bx=bounds(c.x,c.w,vec3(x.x,y.x,z.x),dw);by=bounds(c.y,c.w,vec3(x.y,y.y,z.y),dw);
  }
  vec2 q=.5*uv+.5,ndc=vec2(mix(bx.x,bx.y,q.x),mix(by.x,by.y,q.y));
  gl_Position=c.w+length(dw)<=.08?vec4(2.,2.,0.,1.):vec4(ndc,0.,1.);
  vec2 focal=vec2(length(vec3(vp[0].x,vp[1].x,vp[2].x)),length(vec3(vp[0].y,vp[1].y,vp[2].y)));
  ray=camR*ndc.x/focal.x+camU*ndc.y/focal.y-look;
  localEye=((eye-center)*axes)/radius;localRay=(ray*axes)/radius;
}
