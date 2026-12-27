#version 120
uniform sampler2D scene;
uniform vec3 clock; // ticks since the stop, ticks since the strike, viewport aspect
uniform int surface;
varying vec2 uv;
varying vec3 eye, metal;

float grey(vec3 c) {
    return dot(c, vec3(.263,.657,.08));
}

// The advancing front steals colour. Once it passes, this is a single fetch of the same
// instant for the whole hold. The old image splits and yields to real motion on the strike.
vec4 stopped() {
    vec2 dir = uv - .5;
    vec2 offset = dir * vec2(clock.z,1.);
    float r2 = dot(offset,offset);
    float r = sqrt(r2);
    float extent = .5*sqrt(clock.z*clock.z+1.);
    float draw = smoothstep(-8.,-.2,clock.y);
    bool release = clock.y >= 0.;
    float u = release ? clock.y : clock.x;
    float front = min(1.2,(u+.72)*.17)*extent;
    float cone = abs(r-front);
    float crest = 1.-smoothstep(.0,.134,cone);
    float kick = release ? 1.-smoothstep(0.,5.1,u) : 1.-smoothstep(.2,5.,u);
    float squeeze = release ? -.034*kick : .009*draw;
    vec2 warp = dir*(1.+squeeze-(release ? .087 : -.046)*crest*kick);
    vec2 at = .5+warp;
    vec3 source = texture2D(scene,at).rgb;
    if (kick > .001) {
        vec2 spread = warp*(.003+.021*crest)*kick;
        source.r = texture2D(scene,at+spread).r;
        source.b = texture2D(scene,at-spread).b;
    }
    float lum = grey(source);
    vec3 silver = vec3(.014,.026,.045) + vec3(.87,.99,1.09)*lum;
    silver *= (1.-.47*smoothstep(.054,1.14,r2))*(1.-.37*draw);
    silver += vec3(.038,.11,.14)*crest*kick;
    vec3 result = mix(source,silver,release ? .58 : 1.-smoothstep(front-.12,front+.1,r));
    if (release) {
        // The captured sky refracts through the contracting edge, then an expanding
        // pressure front displaces it. The near steel meets in the eye, not at the border.
        float impact = exp2(-1.94*(u-.88)*(u-.88));
        float bloom = exp2(-r2*32.) + .45*exp2(-r2*6.);
        float wave = exp2(-84.*cone*cone) * kick;
        vec3 dragged = .5*(texture2D(scene,.5+warp*.81).rgb + texture2D(scene,.5+warp*.93).rgb);
        result = mix(result,dragged,.42*wave);
        result += vec3(.39,.312,.21)*wave + vec3(.084,.055,.027)*kick;
        result += vec3(1.,.846,.598)*impact*(.89*bloom + .37*exp2(-350.*r2));
        return vec4(result,(.42+.52*smoothstep(front-.14,front+.28,r))*(1.-smoothstep(.4,6.7,u)));
    }
    return vec4(result,1.);
}

// A camera-space steel section with the captured arena in its facets. Only the engraved
// channels conduct the last warm reflection from the guard to the point.
vec4 blade() {
    vec3 n = cross(dFdx(eye),dFdy(eye));
    n *= inversesqrt(max(1.e-15,dot(n,n)));
    vec3 v = normalize(-eye);
    vec3 l = normalize(vec3(-.53,.78,.37));
    float fresnel = 1.-abs(dot(n,v));
    float spec = pow(abs(dot(n,normalize(l+v))),26.);
    vec3 reflected = texture2D(scene,.5+.46*reflect(-v,n).xy).rgb;
    float bright = smoothstep(.45,.89,metal.b);
    float gold = smoothstep(.12,.34,metal.r-metal.b);
    float face = .27+.41*abs(dot(l,n))+.19*fresnel*fresnel;
    vec3 color = metal*face;
    color += (.037+.127*bright)*vec3(.63,.92,1.) + grey(reflected)*vec3(.21,.34,.42);
    color += (.33+.39*bright)*spec*vec3(1.,.95,.79);
    float x = abs(uv.x);
    float z = uv.y;
    float recess = abs(x-.041-.013*z);
    float bevel = (1.-smoothstep(.001,.005+fwidth(x),recess))*smoothstep(.45,.72,z)*(1.-smoothstep(2.49,2.65,z));
    float groove = 1.-smoothstep(.001,.006+fwidth(x),abs(x-.016));
    float seal = 1.-smoothstep(.012,.043,abs(abs(z-2.28)-2.6*x));
    float script = max(bevel*.59,seal*(1.-smoothstep(.09,.136,x)));
    color += script*vec3(.77,.48,.17)*(1.-bright*.5);
    float gather = smoothstep(-8.,-5.,clock.y);
    float spark = exp2(-8.*abs(z-max(0.,-.68*clock.y-.34)));
    float point = exp2(-4.3*z);
    float ridge = .5+.5*cos(5.1*z+eye.x*.61+eye.y);
    color += vec3(.36,.78,1.)*(.49*point+.083*groove+.21*ridge*ridge*bright);
    color += vec3(1.,.72,.29)*gather*(.36*spark+.75*gold*spark+.64*point+.32*groove);
    if (clock.y >= 0.) {
        float impulse = 1. - smoothstep(.12,1.6,clock.y);
        color += vec3(1.,.85,.58)*(.31+1.12*point+.48*groove)*impulse;
    }
    return vec4(color,1.);
}

void main() {
    if (surface == 0) gl_FragColor = stopped();
    else gl_FragColor = blade();
}
