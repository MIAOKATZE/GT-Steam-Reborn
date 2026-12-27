#version 120
uniform vec2 clock;
varying vec3 local, cameraSpace;
varying vec2 sheet;
varying vec4 ink;

float grain(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(.1031,.1030,.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise2d(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f*f*(3.-2.*f);
    return mix(mix(grain(i), grain(i + vec2(1.,0.)), f.x),
               mix(grain(i + vec2(0.,1.)), grain(i+1.), f.x), f.y);
}

float swell(vec2 p) {
    mat2 m = mat2(1.61,1.2,-1.2,1.61);
    return .55*noise2d(p) + .28*noise2d(m*p) + .17*noise2d(m*m*p);
}

vec4 tide(float t) {
    vec2 p = vec2(local.x, sheet.y*27.);
    vec2 drift = vec2(.72*sin(t*.058+1.3*p.y),-t*.29);
    float broad = swell(p*vec2(.56,.288)+drift*.37);
    vec2 q = p + vec2(1.35*broad,.83*sin(2.1*p.x+1.73*broad)) + drift;
    float wash = swell(q*vec2(2.4,1.25));
    float spray = noise2d(q*vec2(8.,6.));
    float vein = abs(swell(q*vec2(.98,.46)+broad*2.)-.51);
    float lace = 1.-smoothstep(.017,.065,vein);
    vec3 n = cross(dFdx(cameraSpace),dFdy(cameraSpace));
    n = normalize(n*inversesqrt(max(.0000001,dot(n,n))) + vec3((broad-.5)*.54,.49*(wash-.53),.29*(spray-.6)));
    vec3 view = normalize(-cameraSpace);
    float rim = pow(1.-clamp(abs(dot(n,view)),0.,1.),3.);
    vec3 light = normalize(vec3(-.33,.84,.38));
    float sheen = pow(max(0.,dot(n,normalize(light+view))),24.);
    float through = clamp(.079 + .057*local.y + .55*(broad-.47) + .18*(wash-.35),0.,1.);
    vec3 water = mix(vec3(.001,.023,.052),vec3(.018,.38,.45),through);
    water *= .7+.36*max(0.,dot(light,n));
    water += vec3(.12,.39,.44)*(sheen*.66+rim*.47+.19*lace*through);
    water += vec3(.1,.31,.31)*max(0.,.3-vein)*2.1*(.37+.56*through);
    float brine = sheet.x+.67*(wash-.49)+.74*(broad-.49)+.28*(spray-.46)+.34*lace;
    float foam = smoothstep(.60,1.07,brine)*(.60+.40*spray);
    vec3 milk = mix(vec3(.33,.63,.66),vec3(.88,1.,.993),clamp(wash+.41*lace+.23*sheet.x,0.,1.));
    float opacity = clamp(.86-.29*through+.17*rim+.19*foam,0.,1.);
    return vec4(sqrt(max(vec3(0.),mix(water,milk,foam))),ink.a*opacity);
}

// The bright centre, never the outside of its halo, is the server's boundary.
// Give a distant line at least a sample of coverage without widening the close-up core.
vec4 edge() {
    float d = abs(sheet.x);
    float aa = clamp(fwidth(sheet.x)*.48,.035,.53);
    float core = 1.-smoothstep(.035,.175+aa,d);
    float fringe = max(0.,1.-d);
    float glow = fringe*fringe;
    vec3 color = mix(vec3(.11,.57,.93)*ink.rgb,ink.rgb,.22+.72*core);
    return vec4(color,ink.a*(.58*glow+.42*core));
}

void main() {
    float t = clock.x;
    if (sheet.y < -.5) {
        vec2 p = local.xz;
        float nearEdge = min(sheet.x,1.-sheet.x);
        float glint = .5 + .5*cos(1.45*(p.x+p.y)-t*.21);
        float tone = .76 + .18*glint*glint*glint + .22*exp2(-nearEdge*22.);
        if (abs(clock.y-8.) < .25) {
            // The two long tracks meet at the crossing. Dim the overlap and let a narrow
            // reflection travel down each one; the actual width stays constant.
            float along = abs(2.*(sheet.y+1.5));
            float caustic = abs(fract(along-.038*t)-.5);
            float center = exp2(-32.*abs(sheet.x-.5));
            tone = (.64+.26*glint+.47*center+.39*exp2(-28.*caustic))*(.64+.36*smoothstep(0.,.14,along));
        }
        if (abs(clock.y-12.) < .25) {
            vec2 cell = fract(p*.97)-.5;
            float wave = fract(.065*t+grain(floor(p*.97)));
            tone += .81*exp(-45.*abs(length(cell)-.55*wave))*(1.-wave);
        }
        if (abs(clock.y-7.) < .25) {
            // The shadow hardens at the square boundary as the reflected court descends.
            float z = 1.-abs(2.*(sheet.y+1.5));
            float shade = smoothstep(0.,mix(.22,.012,smoothstep(48.,80.,t)),min(2.*nearEdge,z));
            tone *= 1.-.78*shade;
        }
        if (abs(clock.y-1.) < .25) {
            float gap = max(.07,6.-5.98*smoothstep(18.,64.,t));
            float across = abs(local.z-14.);
            float grainLine = abs(fract(across*10./gap)-.5);
            tone += (1.-smoothstep(.1,.24,grainLine))*.72*(1.-smoothstep(gap,gap+.12,across));
        }
        if (abs(clock.y-12.) < .25) {
            float rise = smoothstep(24.,58.,t)*(1.-smoothstep(64.,73.,t));
            float gather = max(rise,smoothstep(70.,80.,t)*(1.-smoothstep(87.,93.,t)));
            tone += gather*(.33+.16*sin(5.*local.x+.49*t+1.4*sin(3.*local.z)));
        }
        gl_FragColor = vec4(ink.rgb*tone,ink.a*max(.46,tone)*(.25+.75*smoothstep(0.,.064,nearEdge)));
    } else if (sheet.y < 1.4) {
        gl_FragColor = tide(t);
    } else if (sheet.y < 2.5) {
        float x = abs(sheet.x);
        float nearFade = smoothstep(.43,1.72,-cameraSpace.z);
        gl_FragColor = vec4(ink.rgb + .17*exp(-5.*x),ink.a*nearFade*(1.-smoothstep(.12,1.,x)));
    } else if (sheet.y > 9.5) {
        // One stroke supplies both the lightning filament and its rounded blue corona.
        float tip = max(0.,abs(sheet.y-10.5)-.336)*6.1;
        float d = length(vec2(sheet.x,tip));
        float core = 1.-smoothstep(.03,.227,d);
        float glow = max(0.,1.-d);
        float energy = min(1.,.7*glow*glow+.58*core);
        gl_FragColor = vec4(mix(ink.rgb,vec3(.94,1.,1.),core),ink.a*energy*smoothstep(.47,1.78,-cameraSpace.z));
    } else if (sheet.y > 8.5) {
        gl_FragColor = edge();
    } else if (sheet.y > 5.5) {
        // Only the narrow side strips enter this branch. The centre of the HUD has no geometry.
        float along = sheet.y - 6.;
        float depth = sheet.x;
        float jitter = noise2d(vec2(along*21.-.043*t, depth*2.6+t*.016));
        float vein = .17 + .29*jitter + .071*sin(along*43.+t*.19);
        float g = abs(depth-vein);
        float branch = abs(depth - .55*vein - .08*cos(along*57.-t*.28));
        float spark = pow(max(0.,cos(along*24.-t*.32)),5.);
        float streak = exp(-64.*g) + .73*exp(-87.*branch);
        float glow = (.39+.71*spark)*exp(-9.*g);
        vec3 color = mix(vec3(.91,.062,.012),vec3(1.,.74,.29),min(1.,streak+glow*.34));
        gl_FragColor = vec4(color,ink.a*(.40+glow+.95*streak));
    } else if (sheet.y > 3.5) {
        float dash = .5 + .5*cos((local.x+local.z)*1.69+t*.071);
        float trail = .5 + .5*cos(local.y*.71 - t*.4 + sheet.x*10.18);
        float nearFade = smoothstep(.35,1.6,-cameraSpace.z);
        if (abs(clock.y-9.) > .25 && ink.b > .45)
            nearFade *= smoothstep(0.,.065,min(sheet.x,1.-sheet.x));
        gl_FragColor = vec4(ink.rgb*(.65+.26*dash+.21*trail),ink.a*(.49+.22*dash+.18*trail)*nearFade);
    } else {
        gl_FragColor = ink;
    }
}
