#version 120
uniform sampler2D worldDepth;
uniform mat4 eyeFromClip;
uniform vec4 screen;
uniform float clock;
varying vec4 a, m, b, lightColor;
varying float pixelScale;

// Closest point on a finite emitter to a camera ray. Keep the actual axial distance
// so an opaque object in front of a light stops the glow, even at an oblique angle.
vec3 perpendicular(vec3 x, vec3 ray) {
    return x - ray * dot(x,ray);
}
float ratio(vec3 offset, vec3 axis) {
    return clamp(-dot(offset,axis) / max(.000001,dot(axis,axis)), 0., 1.);
}

// Nearest point on either half-chord followed by a constrained refinement on the
// quadratic itself. The input coordinates are relative to the ray (or the receiver).
float closest(vec3 p, vec3 mid, vec3 end) {
    vec3 v = mid - p, w = end - mid;
    float x = ratio(p, v), y = ratio(mid, w);
    vec3 x0 = p + x * v, y0 = mid + y * w;
    float t = .5 * (dot(x0,x0) < dot(y0,y0) ? x : 1. + y);
    vec3 bend = 2. * (w - v), tangent = 2. * v - .5 * bend;
    vec3 delta = p + t * (tangent + t * bend);
    vec3 slope = tangent + 2.*t*bend;
    return clamp(t - dot(delta,slope) / max(.00001,dot(slope,slope)), 0., 1.);
}
vec3 pointOnArc(float t) {
    vec3 line = mix(a.xyz,b.xyz,t);
    return line + 4.*t*(1.-t)*(m.xyz - .5*(a.xyz+b.xyz));
}
void main() {
    vec2 uv = (gl_FragCoord.xy - screen.xy) * screen.zw;
    float raw = texture2D(worldDepth,uv).r;
    vec4 h = eyeFromClip * vec4(uv*2.-1.,raw*2.-1.,1.);
    vec3 hit = h.xyz / max(.000001,h.w);
    float depth = max(.001,length(hit));
    vec3 ray = hit / depth;
    vec3 normal = cross(dFdx(hit),dFdy(hit));
    normal *= inversesqrt(max(1.e-20,dot(normal,normal)));

    bool bead = m.w > 15.5;
    bool arc = m.w > 7.5 && !bead;
    float style = arc ? m.w - 8. : m.w;
    float t = 0.;
    vec3 center = a.xyz;
    if (arc) {
        t = closest(perpendicular(a.xyz,ray),perpendicular(m.xyz,ray),perpendicular(b.xyz,ray));
        center = pointOnArc(t);
    } else if (!bead) {
        t = ratio(perpendicular(a.xyz,ray),perpendicular(b.xyz-a.xyz,ray));
        center = mix(a.xyz,b.xyz,t);
    }
    float z = dot(ray,center);
    vec3 separation = center - z * ray;
    float distanceSq = dot(separation,separation);
    float reach = b.w;
    float width = a.w;
    if (distanceSq > max(3.3*width*width,reach*reach) || z <= 0.) discard;
    float fall = 1.;
    vec3 hue = lightColor.rgb;
    vec3 fringe = hue;
    if (style > 1.5 && style < 3.5) {
        fall = 1. - .97 * smoothstep(.03,1.,t);
        width *= 1. - .6*t;
        // Gold to amethyst for the crown, indigo to blue-white for optical trails.
        if (style < 2.5) fringe = mix(hue,vec3(.54,.19,1.),.26+.54*t);
        else {
            hue = mix(hue,vec3(.37,.92,1.),.34);
            fringe = mix(vec3(.17,.45,1.), vec3(.53,.13,1.),t);
        }
    } else if (style > 5.5 && style < 6.5) {
        fall = .94 + .06 * sin(clock * .81 + 17.*t);
        fringe = vec3(1.,.11,.018);
    }

    float radius = max(.001,width);
    float pixel = pixelScale * screen.w * max(.1,z);
    float sigma = max(bead ? radius*.195 : radius*.083,pixel*.68);
    float rr = distanceSq / (radius*radius);
    float core = exp2(-distanceSq / (sigma*sigma));
    float scatter = exp2(-3.65*rr) + .32*exp2(-1.76*rr);
    // Integrate the visible fraction of each lobe up to the actual opaque receiver.
    float seen = smoothstep(-.78,.78,(depth-z)/radius);
    float exposed = smoothstep(-1.2,1.2,(depth-z)/sigma);
    float proximity = smoothstep(.14,max(.95,2.35*radius),z);
    vec3 whiteHot = mix(hue,vec3(1.,.987,.93),.74);
    float intensity = lightColor.a * fall;
    vec3 air = proximity * (whiteHot * (core * 1.45 * exposed)
        + (hue * .19 + fringe * .37) * scatter * seen);
    air *= 1. - smoothstep(2.,3.22,rr);

    vec3 reflected = vec3(0.);
    if (reach > .001 && raw < .999999 && abs(depth - z) <= reach + width + length(b.xyz-a.xyz)) {
        float u = 0.;
        if (arc) u = closest(a.xyz-hit,m.xyz-hit,b.xyz-hit);
        else if (!bead) u = ratio(a.xyz-hit,b.xyz-a.xyz);
        vec3 next = arc ? pointOnArc(u) : mix(a.xyz,b.xyz,u);
        vec3 delta = next - hit;
        float d2 = dot(delta,delta);
        float lamp = max(0.,1.-d2/(reach*reach));
        float facing = max(0., dot(normal,delta) * inversesqrt(.005+d2));
        float mask = 1. - smoothstep(.01*reach,.48*reach,dot(ray,delta));
        float energy = lamp*lamp * (.36 + .57*facing) * mask / (1. + 2.5*d2/(reach*reach));
        reflected = energy * mix(hue,fringe,.38);
    }
    vec3 radiance = intensity * (air + reflected);
    gl_FragColor = vec4(1. - exp2(-1.42*radiance),0.);
}
