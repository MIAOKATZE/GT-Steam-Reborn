#version 120
// GTSR building-workbench field material, ported to the GLSL 1.20 compatibility draw path.
uniform vec3 tint,camR,camU,localR,phase;
uniform vec3 flowPhase;
uniform float radius,seconds,seed,spin,strength,level,period,refraction,activity,warpRadius;
uniform float horizonPower,wavePower,wavePeriod,waveSeed,waveRange;
uniform vec3 accent;uniform sampler2D scene;uniform vec2 screen,screenOrigin;
uniform int form,regime,pass,nearSide,pattern;
varying vec2 uv;varying vec3 surface;varying float side,light,opacity;
varying float droplet;
const float tau=6.283185307;
float safeClamp(float v){return (v>=0.0&&v<=1.0)?v:((v>1.0)?1.0:0.0);}
vec3 safeClamp3(vec3 v){return vec3(safeClamp(v.x),safeClamp(v.y),safeClamp(v.z));}
vec4 safeOut(vec3 rgb,float a){return vec4(safeClamp3(rgb),safeClamp(a));}

vec2 opticalWarp(vec2 q,float time,float seed,float regime,float amount,float wave,out float weight){
  float r=length(q);
  vec2 n=q/max(r,.001),tangent=vec2(-n.y,n.x);
  float a=atan(q.y,q.x),t=time+seed*.17;
  float outer=regime>1.5?5.6:regime>.5?7.8:4.5;
  float annulus=smoothstep(.87,1.05,r)*(1.-smoothstep(outer*.80,outer,r));
  float shoulder=exp(-4.9*abs(r-1.15));
  float skirt=1./(1.+.46*r*r);
  float offset=.26*shoulder+.48*skirt,twist=.0;
  if(regime>1.5){
    float tide=sin(2.*a-2.8*r+.61*t);
    offset=.34*shoulder+skirt*(.56+.74*tide);
    twist=tide*(.29*shoulder+.91*skirt);
  }else if(regime>.5){
    // Bend the fronts as they travel across the annulus and feather the shear at each crack.
    float sector=floor((a+3.141593)*1.27324+.13*sin(4.*r-.7*t));
    float pulse=pow(max(0., .5+.5*cos(1.83*t+sector*.67)),5.);
    float fault=sin(3.*a+t*.42+3.16*r+.31*sin(5.*r-t*.7));
    float sweep=fract(t*.235+seed*.033),front=1.2+6.55*sweep;
    float gap=r-front-.36*sin(3.*a+.7*t)-.14*sin(7.*a-t);
    float shock=exp(-3.3*abs(gap))-.34*exp(-2.6*abs(gap+.87));
    shock*=min(1.,wave)*smoothstep(.0,.10,sweep)*(1.-smoothstep(.76,1.,sweep));
    float shear=2.*smoothstep(-.16,.16,fault)-1.;
    offset=(.47+.93*pulse)*shoulder+.56*skirt+(.35+.78*pulse)*shock;
    twist=(.20+.58*pulse)*shear*(shoulder+.73*skirt)+.83*shock*shear;
  }
  weight=annulus*amount*min(1.,5.*(abs(offset)+abs(twist)));
  return (n*offset+tangent*twist)*amount;
}

// Bending a grazing ray reveals a compressed strip of the far hemisphere, including its native markings.
vec3 horizonSurface(vec2 q,float r,float power){
  float edge=smoothstep(.59,1.,r),theta=asin(min(1.,r))+.73*power*edge;
  float twist=.14*power*edge;
  vec2 radial=mat2(cos(twist),sin(twist),-sin(twist),cos(twist))*q/max(r,.0001);
  return vec3(radial*sin(theta),cos(theta));
}
vec3 captureSurface(vec3 surface,vec2 q,float r,float power,vec3 accent,float pole){
  float az=atan(q.y,q.x)-pole,approach=.5+.5*cos(az-.66);
  float inner=.90-.12*power-.032*approach;
  float capture=smoothstep(inner,.979,r);
  vec3 redshift=mix(surface*vec3(.94,.65,.53),accent*.035,.59);
  return mix(surface,redshift,capture*min(.98,.44+.49*power)*(.85+.15*(1.-approach)));
}
vec4 photonEdge(vec2 q,float time,float seed,float power,vec3 tint,vec3 accent,float pole,float regime){
  float r=length(q),a=atan(q.y,q.x)-pole,phase=time*.64+seed*.117;
  float t=regime>.5&&regime<1.5?phase*1.51:phase*.37;
  float phi=regime<.5?.68+.19*sin(t):t+.42*sin(.73*t);
  float sweeping=exp(-3.5*(1.-cos(a-phi)));
  float counter=exp(-7.*(1.-cos(a+1.34*t+.8)));
  float flash=pow(max(0., .5+.5*cos(t*1.73+.42)),5.)*(regime<.5?.12:1.);
  float aa=min(.13,max(.005,.5*fwidth(r)));
  float shadow=smoothstep(.91-aa,.976,r)*(1.-smoothstep(1.01,1.055+aa,r));
  float limb=1.-smoothstep(.008,.020+aa,abs(r-1.034));
  float fringe=exp(-abs(r-1.059)*33.)*smoothstep(1.028-aa,1.060,r);
  float splinter=exp(-abs(r-1.115-.018*cos(a-phi))*58.)*sweeping*(.15+.85*flash);
  float flux=.26+.82*sweeping+.45*counter+.35*flash*sweeping;
  vec3 hot=mix(accent,vec3(.94,.98,1.),.55+.35*sweeping);
  vec3 rim=mix(tint*.48,hot,min(1.,.24+.76*sweeping+.58*counter));
  vec3 ink=mix(vec3(.007,.014,.026),tint*.036,.35);
  float dark=shadow*(.78+.19*counter),lit=limb*min(1.,.065+.96*sweeping+.51*counter+.18*flash*sweeping);
  float haze=fringe*(.032+.43*sweeping)+splinter*.35;
  float coverage=clamp(max(dark,lit)+haze,0.,1.);
  vec3 dispersion=mix(hot,mix(accent,vec3(.60,.83,1.),.55),counter*.77);
  vec3 rgb=(ink*dark*(1.-lit)+rim*lit*(.71+.61*flux)+dispersion*haze)/max(.001,coverage);
  return vec4(rgb,clamp((.34+.69*power)*coverage,0.,1.));
}

vec2 horizonLens(vec2 q,float power,float pole,out float mask){
  float r=length(q),a=atan(q.y,q.x)-pole;
  float edge=smoothstep(.96,1.065,r)*(1.-smoothstep(1.095,1.48,r));
  vec2 n=q/max(.001,r);
  mask=min(1.,power*.67*edge);
  return edge*power*(n*.57+vec2(-n.y,n.x)*(.28*sin(a)));
}
// A moving pair of refracted arcs leaves the limb; between fronts the scenery recovers.
vec2 gravityWave(vec2 q,float time,float seed,float period,float reach,float strength,out float mask,out float shine){
  float r=length(q),a=atan(q.y,q.x),t=time*6.2831853/period+seed*.117;
  float age=fract(t/6.2831853),burst=floor(t/6.2831853);
  float heading=seed*.83+burst*2.39996+.30*sin(t);
  float sectors=exp(-2.5*(1.-cos(a-heading)))+.44*exp(-5.*(1.-cos(a-heading-2.82)));
  float front=mix(1.13,max(1.2,reach),1.-pow(max(0., 1.-age),1.26));
  float gap=r-front-.19*age*sin(3.*a-heading);
  float width=.095+.029*front;
  float crest=exp(-pow(gap/width,2.))*sectors*smoothstep(.02,.12,age)*(1.-smoothstep(.66,1.,age));
  vec2 n=q/max(.001,r),tangent=vec2(-n.y,n.x);
  mask=clamp(strength*.96*crest,0.,1.);
  shine=crest*strength*.18;
  return (n*.91+tangent*.29)*crest*strength;
}


vec4 arcLight(vec3 dye){
  float x=abs(uv.x),spine=exp(-x*x*9.);
  vec3 gas=mix(mix(accent,dye,.33),vec3(.53,.63,1.),.53),channel=mix(gas,vec3(.92,.98,1.),.88);
  return vec4(mix(gas,channel,spine),level*strength*opacity*(1.08*spine+.44*(1.-x)));
}
vec4 condensation(vec3 dye){
  if(droplet>.5){
    float sq=dot(uv,uv);
    vec3 frost=mix(mix(dye,accent,.65),vec3(.83,.91,.98),.68);
    return vec4(frost,level*strength*opacity*(.50+.76*light)*exp(-2.1*sq)*(1.-smoothstep(.55,1.,sq)));
  }
  float x=abs(uv.x),grain=uv.y*24.;
  float drops=.60+.40*cos(grain+1.7*sin(grain*.39))*(1.-smoothstep(.7,3.,fwidth(grain)));
  float mist=exp(-3.8*x*x)*drops,head=exp(-5.*x*x)*light;
  vec3 vapor=mix(mix(dye,accent,.62),vec3(.78,.90,.98),.70);
  return vec4(mix(vapor,vec3(1.,.99,.96),light),level*strength*opacity*(.68*mist+1.04*head));
}


float hash(vec3 p){p=fract(p*.1031);p+=dot(p,p.yzx+33.33);return fract((p.x+p.y)*p.z);}
float noise(vec3 p){
  vec3 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
  return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
    mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x),f.y),f.z);
}


float tidalParcel(float a,float r,float origin){
  float winding=a+2.55*log(1.+3.*r);
  vec2 xy=vec2(cos(winding),sin(winding));
  float eddy=noise(vec3(2.65*xy,4.2*r+origin));
  float grain=noise(vec3(6.4*xy,8.1*r+1.45*eddy+origin));
  float crest=.5+.5*cos(winding-.72+.69*eddy);
  float arm=pow(max(0., .5+.5*cos(2.*winding+.66*(eddy-.5))),3.5);
  float wake=pow(max(0., .5+.5*cos(2.*winding+2.12+.6*eddy)),6.);
  return .125+arm*(.24+.76*crest+.28*eddy)*(.84+.28*grain)+wake*(.09+.17*grain)+.06*grain;
}
float tidalDisk(float a,float r,vec2 angles,float origin){
  float outer=smoothstep(.22,.64,r);
  if(outer>=1.)return tidalParcel(a-angles.y-origin,r,origin);
  float inner=tidalParcel(a-angles.x-origin,r,origin);
  if(outer<=0.)return inner;
  return mix(inner,tidalParcel(a-angles.y-origin,r,origin),outer);
}
float auroralCurtain(float a,float height,float edge,float hem,float origin){
  float curl=a+.18*height+.11*sin(2.*a+origin);
  float crest=pow(max(0., .5+.5*cos(curl-origin)),2.);
  float folds=.5+.5*cos(3.*curl+.68*sin(curl+origin)+origin);
  float rake=22.*curl+sin(3.*curl+.5*height)+.42*sin(5.*curl-origin);
  float width=fwidth(rake);
  // Filter both harmonics of a squared filament profile down to their mean at atlas scale.
  float threads=.375+.5*cos(rake)*(1.-smoothstep(.65,2.9,width))
    +.125*cos(2.*rake)*(1.-smoothstep(.65,2.9,2.*width));
  return edge*(.15+.29*crest+.19*folds*folds)*(.43+.80*threads)
    +hem*(.10+.24*crest+.11*folds);
}

float ridge(float x,float width){return exp(-abs(x)/max(fwidth(x)*.65,width));}
void main(){
  vec3 dye=max(tint,vec3(.032)),ice=mix(dye,vec3(.82,.93,1.),.36);
  float poleAngle=atan(dot(localR,camU),dot(localR,camR)+.0001);
  if(pass==10){
    vec2 q=uv*warpRadius;float weight;
    vec2 delta=opticalWarp(q,seconds*(.35+.65*activity),seed,float(regime),refraction,wavePower,weight);
    float edgeMask;
    delta+=horizonLens(q,horizonPower*refraction,poleAngle,edgeMask);
    weight=max(weight,edgeMask);
    float shine=0.;
    if(wavePower>0.){
      float mask;
      delta+=gravityWave(q,seconds,waveSeed,wavePeriod,waveRange,wavePower*refraction,mask,shine);
      weight=max(weight,mask);
    }
    if(weight<.004)discard;
    vec2 st=(gl_FragCoord.xy-screenOrigin)/screen;
    vec2 offset=delta/(max(fwidth(q.y),.0001)*screen);
    vec3 warped=texture2D(scene,clamp(st+offset,vec2(0.),vec2(1.))).rgb;
    if(regime==1)warped.r=mix(warped.r,texture2D(scene,st+offset*1.25).r,.6*activity);
    gl_FragColor=safeOut(warped+accent*shine,weight*level);return;
  }
  if(pass==5){float d=dot(uv,uv);gl_FragColor=safeOut(ice,exp(-5.5*d));return;}
  if(pass==0){
    vec2 q=uv*2.12;float r=length(q),a=atan(q.y,q.x),t=seconds*spin+seed*.031;
    // The projected silhouette is always a circle. Fractures displace material inside it.
    float d=r-1.,width=max(.009,fwidth(d));
    float mask=1.-smoothstep(-width,width,d),z=sqrt(max(0.,1.-min(1.,r*r)));
    vec3 ray=horizonSurface(q,r,horizonPower);
    vec3 normal=normalize(camR*ray.x+camU*ray.y+cross(camR,camU)*ray.z);
    vec3 unit=vec3(dot(normal,localR),normal.y,dot(normal,cross(localR,vec3(0,1,0))));
    float cs=cos(t),sn=sin(t);unit.xz=mat2(cs,-sn,sn,cs)*unit.xz;
    float seam=dot(unit,normalize(vec3(.69,-.42,.57)))+.17*sin(3.8*unit.y+t*.32);
    float rupture=pow(max(0., .5+.5*cos(t*1.9+seed*.11)),4.)*activity;
    if(regime==1)unit.xz+=sign(seam)*vec2(.18,.09)*rupture;
    vec3 pos=unit+seed*.19;
    float coarse=noise(pos*3.2+vec3(0,t*.16,0));
    float cells=noise(pos*10.2+vec3(coarse*.95,t*.24,-coarse*.54));
    float fine=noise(pos*23.+cells*.8);
    float equator=sin(unit.y*12.+3.*coarse+.62*t);
    float flare=regime==1?pow(max(0., .5+.5*sin(2.8*t+seed*.4)),3.):0.;
    float crack=regime==1?ridge(cells+.19*coarse-.59,.046):0.;
    float limb=ridge(d,.029),glint=.25+.75*max(0.,dot(q/max(.001,r),normalize(vec2(-.46,.89))));
    float halo=exp(-max(d,0.)*(form==1?5.4:7.8));
    vec3 rgb;float alpha;
    if(form==0){
      // Optical lens: a dark translucent interior and a narrow chord at phase lock.
      float chord=ridge(q.y+.19*q.x-.105,.032)*exp(-abs(q.x)*1.45);
      rgb=mix(ice*.50,vec3(.024,.052,.084)+dye*.035,mask)
        +limb*mix(ice,vec3(.92,.98,1.),glint)*(.78+.48*phase.z)+chord*(.11+.70*phase.z)*ice;
      if(regime==2)rgb+=ice*.22*ridge(r-.68-.10*coarse,.046)*mask;
      if(regime==0){
        float shoulder=max(0.,dot(normal,normalize(vec3(-.42,.84,.36))));
        rgb+=mask*dye*(.12+.08*cells)*shoulder*shoulder;
      }
      alpha=max(mask*.94,limb+.16*halo);
    }else if(form==1){
      float granule=smoothstep(.23,.79,cells*.69+fine*.31);
      vec3 hot=mix(dye,vec3(1.,.95,.84),.78);
      if(regime==0){
        // Resonant plasma follows latitude. The bright equatorial belt stays coherent as the globe turns.
        float lane=abs(unit.y+.09*sin(unit.x*3.+t*.21));
        float belts=exp(-22.*lane)+.43*exp(-32.*abs(lane-.46));
        rgb=mix(dye*.46,hot,.34*z+.27*z*z)+hot*(.63*belts+.095*granule)+limb*dye*.46;
      }else if(regime==2){
        float spots=smoothstep(.24,.51,noise(pos*2.4+vec3(1.1,t*.05,2.7)));
        rgb=(dye*(.28+1.04*granule)+hot*.31*pow(fine,2.))*(.41+.59*z)*(.25+.75*spots)+limb*dye*.55;
      }else{
        float fissures=ridge(coarse*1.2+.17*cells-.70,.055);
        rgb=dye*(.14+.33*granule)*(.58+.42*z)+hot*(.63+.42*flare)*fissures+limb*dye*.76;
      }
      if(d>0.)rgb=mix(dye,vec3(1.,.88,.7),.32);
      alpha=max(mask,.40*halo*(.50+.5*glint));
    }else if(form==2){
      vec3 pole=normalize(vec3(.52,1.,.23));
      float polar=abs(dot(unit,pole)),spot=pow(polar,17.),bands=.5+.5*cos(polar*23.+coarse*(regime==1?4.:1.8));
      rgb=dye*(.15+.26*z+.20*bands)+ice*(spot*(1.05+.24*sin(2.*t))+.29*limb);
      if(regime==2){
        // An offset dipole supports two auroral ovals and leaves a dark magnetic equator.
        vec3 dipole=normalize(vec3(.84,.34,-.28));
        float cap=dot(unit,dipole),longitude=atan(unit.z,unit.x);
        float ribbon=abs(cap)-.62-.13*sin(longitude*2.+t*.21)-.08*coarse;
        float curtain=exp(-abs(ribbon+.09)*6.)*(.40+.60*pow(max(0., .5+.5*cos(19.*longitude+3.*coarse)),3.));
        rgb=dye*(.10+.15*z+.12*cells)+ice*(.95*ridge(ribbon,.033)+.50*curtain+.63*pow(abs(cap),12.))+.24*limb*ice;
      }else if(regime==1){
        rgb+=ice*(.65*crack*smoothstep(.25,.85,polar)+.62*spot*(.3+flare));
      }
      alpha=max(mask,.23*halo*glint);
    }else{
      float bent=q.y+.24*q.x+.20*sin(2.*q.x+t*.40)*(1.-min(r,1.));
      float reflection=ridge(bent,.080)*(.30+.70*z);
      rgb=dye*(.19+.22*coarse+.27*reflection)+ice*(limb*(.31+.8*glint)+reflection*.11);
      if(regime==2){
        float arm=.5+.5*cos(2.*a+11.*r+1.25*coarse-t*.35);
        float caustic=pow(arm,9.)*smoothstep(.11,.42,r)*(1.-smoothstep(.77,1.,r));
        rgb=dye*(.075+.16*coarse)+ice*(.82*caustic+.24*reflection*r+limb*(.4+.8*glint));
      }else if(regime==1){
        float crescent=ridge(r-.79-.10*sin(2.*a+t),.035)*(.5+.5*sin(a-t));
        rgb=dye*(.06+.09*coarse)+ice*(.71*crescent+limb*(.46+.87*glint)+.56*crack*smoothstep(.66,1.,r));
      }
      alpha=max(mask*.96,.19*halo+limb*.76);
    }
    if(regime==1){
      float fissure=ridge(seam,.043+.021*rupture);
      rgb=mix(rgb,rgb*.52+.035*accent,smoothstep(.025,.11,seam)*rupture);
      rgb+=accent*(fissure*(.38+1.12*rupture)+crack*(.065+.15*rupture))*mask;
    }else if(regime==2){
      float stream=unit.y+.31*sin(atan(unit.z,unit.x)*2.+1.5*coarse+t*.35)+.15*unit.x;
      float current=ridge(abs(stream)-.38,.075);
      rgb=mix(rgb,rgb*.45+accent*(.50+.45*fine),mask*current*(.50+.42*activity));
    }
    if(pattern>0){
      float v=pattern==1?sin(unit.y*18.+.95*coarse):pattern==2?sin(coarse*18.+t*.25):
        pattern==3?sin(atan(unit.z,unit.x)*7.+unit.y*9.+2.8*coarse):pattern==4?cells-.46:seam;
      rgb+=accent*mask*ridge(v,(pattern==4||pattern==5)?.04:.19)*(.18+.24*activity);
    }
    rgb=mix(rgb,captureSurface(rgb,q,r,horizonPower,accent,poleAngle),mask);
    alpha=clamp(alpha,0.,1.)*(1.-smoothstep(1.65,2.1,r))*level;
    if(r>.83&&r<1.45){
      vec4 edge=photonEdge(q,seconds,seed,horizonPower,tint,accent,poleAngle,float(regime));
      float cover=edge.a*level,remaining=alpha*(1.-cover);
      alpha=cover+remaining;rgb=(edge.rgb*cover+rgb*remaining)/max(alpha,.00001);
    }
    gl_FragColor=safeOut(rgb,alpha);return;
  }
  if((nearSide==1&&side<0.)||(nearSide==0&&side>=0.))discard;
  if(nearSide==1&&dot(surface,surface)<radius*radius*.98)discard;
  if(pass==1){
    float r=uv.x,a=uv.y,energy;
    float envelope=smoothstep(0.,.12,r)*(1.-smoothstep(.58,1.,r));
    if(regime==2)energy=tidalDisk(a,r,flowPhase.xy,flowPhase.z);
    else{
      float s=seconds*tau/period/(.76+1.7*r);
      energy=regime==1?(.23+.92*pow(max(0., .5+.5*cos(2.*a-1.8*s+10.*r)),3.))*(.12+.88*smoothstep(-.3,.45,sin(3.*a-.8*seconds+3.*r))):
        .33+.41*exp(-pow(7.*(r-.18),2.))+.15*cos(2.*a+6.*sqrt(r)-s);
    }
    vec3 diskTint=mix(accent,dye,smoothstep(.12,.86,r));
    gl_FragColor=safeOut(mix(diskTint,ice,.18+.41*light),level*strength*envelope*energy*(.52+.48*light));return;
  }
  if(pass==13){vec4 c=arcLight(dye);gl_FragColor=safeOut(c.rgb,c.a);return;}
  if(pass==14){vec4 c=condensation(dye);gl_FragColor=safeOut(c.rgb,c.a);return;}
  if(pass==7){
    float edge=1.-smoothstep(.05,1.,abs(uv.y));
    float hem=exp(-abs(uv.y+.64)*9.);
    vec3 curtain=mix(dye,accent,.52+.43*uv.y);
    if(regime==2){
      float glow=auroralCurtain(uv.x,uv.y,edge,hem,flowPhase.z);
      gl_FragColor=safeOut(curtain,level*strength*opacity*glow);return;
    }
    float ray=.22+.78*pow(max(0., .5+.5*sin(uv.x*41.+2.8*light+seconds*.37)),2.);
    float gap=regime==1?.23+.77*smoothstep(-.34,.58,sin(3.*uv.x-seconds*.73+seed)):1.;
    if(regime==1)curtain=mix(curtain,ice,.33*hem);
    gl_FragColor=safeOut(curtain,level*strength*opacity*gap*(edge*ray*.57+hem*(regime==1?.89:.36)));return;}
  if(pass==8){float outline=abs(uv.x)+.89*abs(uv.y+.19*uv.x);
    if(outline>1.)discard;
    float facet=step(.19*uv.x,uv.y);
    vec3 flake=mix(dye*.18,accent,facet*(.42+.58*light));
    flake+=ice*(.13+.65*pow(max(0., light),8.))*smoothstep(.68,1.,outline);
    gl_FragColor=safeOut(flake,level*strength*opacity);return;}
  if(pass==11){float sector=pow(max(0., .5+.5*cos(3.*uv.x+.5*seconds)),3.);
    gl_FragColor=safeOut(mix(accent,dye,light),level*strength*opacity*sector*(1.-smoothstep(.05,1.,abs(uv.y)))*.76);return;}
  if(pass==9){gl_FragColor=safeOut(mix(dye,accent,light),level*strength*opacity*(1.-smoothstep(.15,1.,abs(uv.y))));return;}
  float cover=pass==4?1.-smoothstep(.58,1.,max(abs(uv.y),abs(uv.x)+.3*abs(uv.y))):
    pass==3?1.:1.-smoothstep(.04,1.,abs(uv.y));
  vec3 color=pass==4?mix(accent,dye,.25+.50*light):mix(accent,ice,.20+.68*light);
  gl_FragColor=safeOut(color,strength*level*cover*opacity);
}
