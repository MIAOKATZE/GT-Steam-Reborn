#version 120
uniform sampler2D scene;
uniform vec3 clock; // ticks since the stop, ticks since the strike, viewport aspect
uniform int surface;
varying vec2 uv;
varying vec3 eye, metal;

float grey(vec3 c) {
    return dot(c, vec3(.263,.657,.08));
}

// One image, taken when time stops. All lens motion, surface reflections and wakes use
// the same clamped clock. Even the light trapped behind the last point stops with it.
vec4 stopped() {
    vec2 dir = uv - .5;
    vec2 offset = dir * vec2(clock.z,1.);
    float r2 = dot(offset,offset);
    float r = sqrt(r2);
    float extent = .5*sqrt(clock.z*clock.z+1.);
    bool release = clock.y >= 0.;
    float u = release ? clock.y : clock.x;
    float front = min(1.2,(u+.62)*.179)*extent;
    float cone = abs(r-front);
    float crest = 1.-smoothstep(.0,.134,cone);
    float kick = release ? 1.-smoothstep(0.,5.1,u) : 1.-smoothstep(.2,5.,u);
    // The arena is still. Refraction from the moving blades compresses only the air.
    float flight = release ? 0. : smoothstep(8.,11.,u);
    float load = flight*(.22+.78*smoothstep(12.,26.,u));
    float thrust = flight*(1.-smoothstep(24.,26.,u));
    float hit = release ? exp2(-1.62*(u-.79)*(u-.79)) : 0.;
    float squeeze = release ? -.042*kick : .024*load;
    vec2 warp = dir*(1.+squeeze-(release ? .103 : -.054)*crest*kick);
    vec2 at = .5+warp;
    vec3 source = texture2D(scene,at).rgb;
    if (kick+load > .001) {
        vec2 spread = warp*((.003+.023*crest)*kick + (.004*load+.008*thrust)*r2);
        source.r = texture2D(scene,at+spread).r;
        source.b = texture2D(scene,at-spread).b;
    }
    if (flight > .001) {
        vec3 blur = texture2D(scene,.5+warp*.93).rgb + texture2D(scene,.5+warp*.82).rgb;
        source = mix(source,.5*blur, (.13*load+.43*thrust)*smoothstep(.01,.44,r2));
    }
    float lum = grey(source);
    vec3 silver = vec3(.006,.018,.038) + vec3(.74,.98,1.20)*lum;
    silver = mix(silver,source,.26);
    silver *= (1.-.54*smoothstep(.049,1.12,r2))*(1.-.14*load);
    silver += vec3(.035,.115,.162)*crest*kick;
    vec3 result = mix(source,silver,release ? .58 : 1.-smoothstep(front-.12,front+.1,r));
    if (release) {
        float bloom = exp2(-r2*22.)+.36*exp2(-r2*5.);
        float wave = exp2(-81.*cone*cone)*kick;
        vec3 dragged = .5*(texture2D(scene,.5+warp*.74).rgb + texture2D(scene,.5+warp*.9).rgb);
        result = mix(result,dragged,.5*wave);
        result += vec3(.29,.365,.45)*wave + vec3(.082,.054,.022)*kick;
        result += vec3(1.,.86,.64)*hit*(.85*bloom + .4*exp2(-280.*r2));
        return vec4(result,(.47+.5*smoothstep(front-.14,front+.28,r))*(1.-smoothstep(.4,6.7,u)));
    }
    return vec4(result,1.);
}

// The original blade mesh supplies both the bevels and the dark enamel. The frozen
// arena stays visible on the polished faces. Only the cutting edge takes full white.
vec4 blade() {
    vec3 n = cross(dFdx(eye),dFdy(eye));
    n *= inversesqrt(max(1.e-15,dot(n,n)));
    vec3 v = normalize(-eye);
    vec3 l = normalize(vec3(-.53,.78,.37));
    float rim = 1.-abs(dot(n,v));
    float spec = pow(abs(dot(n,normalize(l+v))),32.);
    vec3 reflected = texture2D(scene,.5+.46*reflect(-v,n).xy).rgb;
    float bright = smoothstep(.41,.91,metal.b);
    float gold = smoothstep(.12,.34,metal.r-metal.b);
    float face = .53+.49*abs(dot(l,n))+.21*rim*rim;
    vec3 color = metal*face;
    color += bright*vec3(.17,.27,.29) + vec3(.12,.26,.32)*grey(reflected);
    color += (.27+.43*bright)*spec*vec3(1.,.93,.74);
    float x = abs(uv.x);
    float z = uv.y;
    float recess = abs(x-.041-.013*z);
    float bevel = (1.-smoothstep(.001,.005+fwidth(x),recess))*smoothstep(.45,.72,z)*(1.-smoothstep(2.49,2.65,z));
    float groove = 1.-smoothstep(.001,.007+fwidth(x),abs(x-.016));
    float seal = 1.-smoothstep(.012,.043,abs(abs(z-2.28)-2.6*x));
    float script = max(bevel*.59,seal*(1.-smoothstep(.09,.136,x)));
    float point = exp2(-6.3*z);
    float reflection = exp2(-7.*abs(z-1.34-.42*eye.y));
    float rush = smoothstep(8.,25.8,clock.x);
    color += vec3(.29,.77,1.)*(.63*point+.12*groove+.27*reflection*bright);
    color += vec3(1.,.64,.22)*(gold*.29+script*.69*(1.-bright*.65)+rush*(.46*point+.23*groove));
    if (clock.y >= 0.) {
        float impulse = 1.-smoothstep(.36,2.2,clock.y);
        color += vec3(1.,.86,.62)*(.22+.94*point+.47*groove)*impulse;
    }
    return vec4(color,1.);
}

void main() {
    if (surface == 0) gl_FragColor = stopped();
    else gl_FragColor = blade();
}
