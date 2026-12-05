#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.
int imod(int a,int b){return a-(a/b)*b;}
uniform mat4 vp;
uniform vec3 center,camR,camU,localR,kick;
uniform vec3 flowPhase;
uniform float warpRadius,pixelWorld;
uniform float sourcePeriod,sourceSeed,flightTime;
uniform int pathMode,triggerMode,sourceCount;
uniform float radius,seconds,seed,reach,tilt,period,activity;
uniform int pass,regime,form,steps;
varying vec2 uv;
varying vec3 surface;
varying float side,light,opacity;
varying float droplet;
const float tau=6.283185307;
float hash(float v){return fract(sin(v*31.41+seed*.17)*4723.791);}
vec3 local(vec3 p){return localR*p.x+vec3(0.,1.,0.)*p.y+cross(localR,vec3(0.,1.,0.))*p.z;}

vec3 boltPoint(float lane,float f,float fork,float stroke){
  float key=lane*19.+stroke*7.;
  float a=tau*hash(key+.3),h=mix(-.38,.75,hash(key+3.));
  vec3 direction=normalize(vec3(cos(a),h+sin(tilt)*.54,sin(a)));
  vec3 across=normalize(vec3(-sin(a),0.,cos(a))),up=cross(direction,across);
  float split=.36+.23*hash(key+11.);
  float u=fork>.5?mix(split,.79+.20*hash(key+2.),f):f;
  float noise1=mix(hash(key+floor(u*7.)),hash(key+floor(u*7.)+1.),fract(u*7.))-.5;
  float noise2=mix(hash(49.+key+floor(u*17.)),hash(50.+key+floor(u*17.)),fract(u*17.))-.5;
  float len=reach*(.70+.30*hash(key+6.));
  vec3 deviation=across*(noise1*.24+noise2*.10)+up*(.12*sin(7.*u+key)+.07*noise2);
  vec3 pos=direction*mix(radius*.88,len,u)+len*sin(3.14159*u*.89)*deviation;
  if(fork>.5)pos+=len*f*(across*(hash(key+14.)>.5?.32:-.32)+up*(hash(key+16.)-.5)*.38);
  return local(pos);
}
vec3 electricArc(vec2 corner,vec3 look){
  int path=int(gl_Vertex.z)/steps;
  float lane=float(path/2),fork=float(imod(path,2)),k=float(imod(int(gl_Vertex.z),steps));
  float cycle=seconds/period+hash(lane+4.)+seed*.037;
  float age=fract(cycle),stroke=floor(cycle);
  float flash=smoothstep(.0,.026,age)*(1.-smoothstep(.07,.19,age));
  flash+=.72*smoothstep(.22,.237,age)*(1.-smoothstep(.253,.33,age));
  float u=(k+.5+.5*corner.x)/float(steps);
  vec3 a=boltPoint(lane,k/float(steps),fork,stroke),b=boltPoint(lane,(k+1.)/float(steps),fork,stroke);
  vec3 normal=cross(b-a,look);normal=length(normal)<.001?camR:normalize(normal);
  float width=max(max(radius*.17,reach*.011),pixelWorld*.98)*mix(1.,.74,fork)*mix(1.,.72,u);
  uv=vec2(corner.y,u);light=fork;
  opacity=flash*(1.-smoothstep(.78,1.,u))*mix(1.,.62,fork);
  return mix(a,b,.5+.5*corner.x)+normal*corner.y*width;
}
vec3 trackPoint(vec3 dir,vec3 across,float u,float len,int shape,float key){
  vec3 start=dir*(radius*.96);
  if(shape==0)return start+len*u*dir;
  float handed=hash(key+9.)<.5?-1.:1.;
  across*=handed;
  if(shape==1){
    float bend=1.1+1.36*hash(key+4.),a=u*bend;
    return start+len*(dir*sin(a)+across*(1.-cos(a)))/bend;
  }
  vec3 axis=cross(dir,across);
  if(shape==2){
    // Integrate four successive directions. Every turn starts at the previous segment's endpoint.
    float k1=.19+.12*hash(key+7.),k2=.43+.10*hash(key+5.),k3=.68+.11*hash(key+12.);
    vec3 d1=normalize(dir+across*(.47+.61*hash(key+1.))+.19*axis);
    vec3 d2=normalize(dir*(.51+.28*hash(key+3.))-across*.91+axis*(hash(key+15.)-.39));
    vec3 d3=normalize(d2*(.31+.36*hash(key+6.))+across*(1.1+hash(key+10.))+axis*(hash(key+16.)-.31));
    return start+len*(dir*u+(d1-dir)*max(0.,u-k1)+(d2-d1)*max(0.,u-k2)+(d3-d2)*max(0.,u-k3));
  }
  // A tangent lead-in enters a contracting magnetic orbit. The small axial pitch separates the turns in 3D.
  float lead=.28+.10*hash(key+5.);
  float turns=1.32+.60*hash(key+7.),omega=tau*turns,decay=1.32+.52*hash(key+13.);
  float k=decay/omega,gyroradius=.218+.045*hash(key+4.);
  float launchSpeed=lead+gyroradius*omega*(1.+k*k),entry=lead/launchSpeed;
  float s=max(0.,(u-entry)/(1.-entry)),a=omega*s,e=exp(-decay*s);
  float x=e*sin(a)+k*(1.-e*cos(a)),y=1.-e*cos(a)-k*e*sin(a);
  return start+len*(dir*min(u*launchSpeed,lead)+gyroradius*(dir*x+across*y)+axis*.13*s*s);
}
vec3 cloudTrack(vec2 corner,vec3 look){
  float lane=float(int(gl_Vertex.z)/(2*steps)),k=float(imod(int(gl_Vertex.z),steps));
  droplet=imod(int(gl_Vertex.z)/steps,2)==1?1.:0.;
  float clock=seconds/period+hash(lane+34.);
  float age=fract(clock),cycle=floor(clock);
  if(triggerMode!=0){
    float linked=sourceSeed*.117/tau;
    if(triggerMode==2){
      float sourceLane=mod(lane,float(sourceCount));
      linked=fract(sin((sourceLane+4.)*31.41+sourceSeed*.17)*4723.791)+sourceSeed*.037;
    }
    clock=seconds/sourcePeriod+linked-.025-.14*hash(lane+1.);
    age=fract(clock)*sourcePeriod/min(sourcePeriod*.83,period*.64);
    cycle=floor(clock);
  }
  float key=lane*13.+cycle*7.,angle=tau*hash(key+8.),height=1.56*hash(key+14.)-.74;
  vec3 dir=normalize(local(vec3(cos(angle),height,sin(angle))));
  vec3 tangent=normalize(local(vec3(-sin(angle),0.,cos(angle))));
  vec3 transverse=tangent*cos(tilt+.67*height)+cross(dir,tangent)*sin(tilt+.67*height);
  int shape=pathMode==4?int(mod(lane+cycle,4.)):pathMode;
  float len=max(.14,reach-radius)*(.69+.31*hash(key+2.));
  if(droplet>.5){
    // Individual droplets form at fixed places after the particle has passed. They widen and drift out of the track.
    float u=(k+.16+.68*hash(key+k+8.))/float(steps),since=age-flightTime*u;
    float drift=max(0.,since),roll=tau*hash(key+3.*k+4.);
    vec3 scatter=(tangent*cos(roll)+cross(dir,tangent)*sin(roll))*radius*(.025+.33*drift)*hash(key+k+15.);
    float size=max(pixelWorld*.91,radius*(.052+.14*drift))*(.73+.78*hash(k*2.+key));
    opacity=smoothstep(.0,.047,since)*exp(-2.55*drift)*(1.-smoothstep(.73,1.,age));
    light=.40+.60*hash(k+key+53.);uv=corner;
    return trackPoint(dir,transverse,u,len,shape,key)+scatter+(camR*corner.x+camU*corner.y)*size;
  }
  float head=clamp(age/flightTime,0.,1.),f=(k+.5+.5*corner.x)/float(steps)*head;
  vec3 a=trackPoint(dir,transverse,k/float(steps)*head,len,shape,key);
  vec3 b=trackPoint(dir,transverse,(k+1.)/float(steps)*head,len,shape,key);
  vec3 sideVec=cross(b-a,look);sideVec=length(sideVec)<.0001?camR:normalize(sideVec);
  float vapour=max(0.,age-flightTime*f);
  light=(1.-smoothstep(0.,.045,head-f))*(1.-smoothstep(flightTime,flightTime+.09,age));
  opacity=exp(-2.65*vapour)*smoothstep(.0,.028,age)*(1.-smoothstep(.76,1.,age));
  float width=max(radius*(.057+.17*vapour+.036*light),pixelWorld*.87);
  uv=vec2(corner.y,f*len+hash(key)*20.);
  return mix(a,b,.5+.5*corner.x)+sideVec*corner.y*width;
}

vec3 dust(float i,float age){
  float a=i*2.39996+age*age*4.9+seconds*.17;
  float r=mix(reach*(.31+.65*hash(i+9.)),radius*.84,age);
  return local(vec3(r*cos(a),-(1.-age)*reach*sin(tilt)+.09*sin(a),r*sin(a)));
}
vec3 filament(float i,float f){
  float a=i*2.39996+.13*seconds, h=hash(i+3.);
  vec3 n=normalize(vec3(cos(a),h*1.65-.78,sin(a)));
  vec3 tangent=normalize(cross(n,vec3(0.,1.,0.)));
  float pulse=.5+.5*sin(seconds*tau/period+i*.62);
  float rise=(reach-radius)*(.34+.64*h)*(.60+.40*pulse);
  if(regime==1)rise*=.76+.52*pow(pulse,5.);
  return local(n*(radius*(.96+.03*sin(a))+sin(f*3.14159)*rise)
    +tangent*((f-.5)*radius*(.38+.46*h))+vec3(0.,sin(f*tau)*.055*radius,0.));
}
void main(){
  vec2 q=gl_Vertex.xy;uv=q;opacity=1.;light=1.;droplet=0.;
  vec3 look=cross(camR,camU),delta;
  if(pass==0||pass==5||pass==10){
    delta=(camR*q.x+camU*q.y)*radius*(pass==10?warpRadius:pass==5?1.9:2.12);
  }else if(pass==13){
    delta=electricArc(q,look);
  }else if(pass==14){
    delta=cloudTrack(q,look);
  }else if(pass==11){
    float age=fract(seconds/period+seed*.013),angle=(float(int(gl_Vertex.z))+.5+.5*q.x)*tau/float(steps);
    float r=mix(radius*1.12,reach,.18+.82*age),roll=tilt+.28;
    vec3 axis=vec3(cos(angle),sin(angle)*sin(roll),sin(angle)*cos(roll));
    delta=local(axis)*(r+q.y*radius*.068);
    uv=vec2(angle,q.y);opacity=sin(age*3.14159)*(1.-age);light=age;
  }else if(pass==1){
    float a=(float(imod(int(gl_Vertex.z),steps))+q.x*.5+.5)*tau/float(steps);
    float f=(float(int(gl_Vertex.z)/steps)+q.y*.5+.5)/4.;
    float rad=mix(radius*1.15,max(radius*1.20,reach),f);
    float warp;
    if(regime==2){
      float sway=sin(flowPhase.y);
      warp=.10*sin(a+.23*sway)+.045*f*sin(2.*a);
      rad*=1.+.13*f*cos(2.*a+4.*f-.38*sway);
    }else if(regime==1)warp=(.06+.26*f)*sin(a-1.12*seconds)+.07*f*sin(3.*a+seconds);
    else warp=.02*sin(a+.13*seconds);
    vec3 p=vec3(rad*cos(a),rad*warp,rad*sin(a));
    delta=local(vec3(p.x,p.y*cos(tilt)-p.z*sin(tilt),p.y*sin(tilt)+p.z*cos(tilt)));
    uv=vec2(f,a);light=.5+.5*dot(local(vec3(-sin(a),-cos(a)*sin(tilt),cos(a)*cos(tilt))),look);
  }else if(pass==2){
    int lane=int(gl_Vertex.z)/steps;float k=float(imod(int(gl_Vertex.z),steps)),n=float(steps);
    vec3 a=filament(float(lane),k/n),b=filament(float(lane),(k+1.)/n);
    vec3 transverse=cross(b-a,look);transverse=length(transverse)<.0001?camR:normalize(transverse);
    float f=(k+.5+.5*q.x)/n;delta=mix(a,b,.5+.5*q.x)+q.y*transverse*radius*.065;
    opacity=sin(f*3.14159)*(.54+.46*hash(float(lane)+7.));light=.58+.42*sin(f*3.14159);
  }else if(pass==3){
    float pole=int(gl_Vertex.z)<steps?1.:-1.,a=(float(imod(int(gl_Vertex.z),steps))+q.x*.5+.5)*tau/float(steps);
    float f=.5+.5*q.y,phi=seconds*tau/period+seed*.13;
    vec3 axis=normalize(vec3(sin(tilt)*cos(phi),cos(tilt),sin(tilt)*sin(phi)));
    vec3 tang=normalize(cross(axis,abs(axis.y)>.98?vec3(1.,0,0):vec3(0,1.,0)));
    vec3 normal=cross(axis,tang);
    float spread=(.075+f*.20)*radius+(regime==1?.13:.05)*f*sin(a*2.+phi);
    delta=local((radius*.9+reach*f)*pole*axis+(tang*cos(a)+normal*sin(a))*spread);
    opacity=(1.-smoothstep(.56,1.,f))*(.37+.63*pow(abs(dot(look,local(axis))),3.));light=.65+.35*cos(a);
  }else if(pass==4){
    float i=float(int(gl_Vertex.z)),age=fract(hash(i+3.)+seconds*(.80+.33*hash(i+31.))/period);
    vec3 p=dust(i,age);float s=radius*(.044+.086*hash(i+2.));
    delta=p+(camR*q.x+camU*q.y)*s;opacity=smoothstep(0.,.10,age)*(1.-smoothstep(.86,1.,age));light=age;
  }else if(pass==7||pass==9){
    int lane=int(gl_Vertex.z)/steps;float u=(float(imod(int(gl_Vertex.z),steps))+q.x*.5+.5)/float(steps);
    float l=float(lane),a=u*tau+l*.61;
    if(pass==7){
      float azimuth=a,drift=0.,fold,lean,ripple,brightSide;
      if(regime==2){
        azimuth=a-(lane==0?flowPhase.x:flowPhase.y);
        fold=sin(3.*azimuth+l*.8+.32*sin(azimuth+flowPhase.z));
        lean=a-.24*sin(flowPhase.y);
        ripple=7.*azimuth+l*.8;
        brightSide=azimuth;
      }else{
        drift=seconds*tau/period*(regime==1?.82:.36);
        fold=sin(3.*a+l*.8+drift);
        lean=a-drift;
        ripple=7.*a-drift;
        brightSide=lean;
      }
      float ribbon=(.51+.17*l+.07*fold)*reach;
      float lift=(.12+.16*sin(lean)+.10*fold+.056*sin(ripple))*(1.+.55*activity);
      vec3 d=vec3(ribbon*cos(a),reach*(lift+.17*q.y*(.55+.45*fold)),ribbon*sin(a));
      if(regime==1){
        d.y+=reach*(.17*sin(2.*a-1.4*drift)+.08*sin(6.*a+drift)+q.y*.10);
        d.xz*=1.+.11*sin(4.*a-drift)*(.55+.45*q.y);
      }
      delta=local(vec3(d.x,d.y*cos(tilt)-d.z*sin(tilt),d.z*cos(tilt)+d.y*sin(tilt)));
      uv=vec2(azimuth,q.y);opacity=.53+.35*sin(brightSide+l);light=.5+.5*fold;
    }else{
      float rad=reach*(.71+.14*l),roll=tilt+.38*l;
      vec3 plane=vec3(rad*cos(a),rad*sin(a)*sin(roll),rad*sin(a)*cos(roll));
      delta=local(plane)+camU*q.y*max(.012,.036*radius);
      uv=vec2(a,q.y);light=.5+.5*cos(a-seconds*tau/period+l);
      opacity=.20+.70*pow(light,6.);
    }
  }else if(pass==8){
    float i=float(int(gl_Vertex.z)),cycle=seconds/period+seed*.013;
    float age=fract(cycle-floor(i/5.)*.094-.12*hash(i)),batch=floor(cycle-floor(i/5.)*.094-.12*hash(i));
    float a=floor(i/5.)*2.39996+batch*1.74+tilt+.16*hash(i);
    vec3 axis=normalize(local(vec3(cos(a),.92*sin(a*2.3+.41*batch)+.19*hash(i+2.),sin(a))));
    float flight=1.-pow(1.-age,2.),dist=mix(radius*1.03,reach*(.69+.39*hash(i+6.)),flight);
    vec3 normal=cross(axis,look);normal=length(normal)<.001?camU:normalize(normal);
    float spinAngle=age*(3.5+4.*hash(i))+i*.83;
    vec3 blade=normalize(normal*cos(spinAngle)+axis*sin(spinAngle));
    vec3 width=cross(look,blade);width=length(width)<.001?camR:normalize(width);
    delta=axis*dist+(blade*(q.x+.27*q.y)*(.15+.13*hash(i))+width*q.y*.095*(.24+.76*abs(cos(spinAngle))))*radius;
    opacity=sin(min(age*4.,1.)*1.57)*(1.-smoothstep(.50,1.,age));light=.5+.5*cos(spinAngle);
  }else{
    int limb=int(gl_Vertex.z)/48;float u=(float(imod(int(gl_Vertex.z),48))+q.x*.5+.5)/48.;
    float a=3.14159*u,s=limb==0?1.:-1.;
    vec3 axis=local(vec3(0,cos(tilt),sin(tilt))),major=cross(axis,look);
    float inclination=length(major);major=inclination>.001?major/inclination:camR;
    vec3 minor=cross(look,major),n=cos(a)*major+s*sin(a)*minor;
    delta=radius*(1.25*cos(a)*major+s*1.08*sin(a)*minor+look*1.025+n*q.y*.067);
    uv=vec2(u,q.y);opacity=pow(inclination,3.)*sin(a)*(limb==0?.58:.17);
  }
  surface=delta;side=dot(delta,look);
  // The star and its apparent limb move together. Distant ejecta keeps its inertia.
  float coupling=pass==0||pass==5||pass==10?1.:1.-smoothstep(radius,max(radius*3.,reach*.68),length(delta));
  gl_Position=vp*vec4(center+delta+kick*coupling,1.);
}
