#version 120
uniform mat4 clip;
uniform vec4 heads[24], mids[24], tails[24], tints[24];
varying vec4 a, m, b, lightColor;
varying float pixelScale;

// The quad is only a conservative work bound. Neither its UV nor its plane determines radiance.
vec2 extent(vec3 p, float r, vec2 side) {
    vec4 v = clip * vec4(p, 1.);
    vec2 size = vec2(abs(clip[0].x) + abs(clip[2].x), abs(clip[1].y) + abs(clip[2].y));
    vec2 farthest = v.xy * side + size * r;
    return farthest / max(vec2(.025), vec2(v.w) - sign(farthest) * r);
}
void main() {
    int i = int(gl_Vertex.z + .01);
    a = heads[i];
    m = mids[i];
    b = tails[i];
    lightColor = tints[i];
    pixelScale = 2. / max(.1, abs(clip[1].y));
    vec2 side = gl_Vertex.xy;
    float radius = max(a.w * 1.84, b.w) + .025;
    vec2 limit = max(extent(a.xyz, radius, side), extent(b.xyz, radius, side));
    float nearZ = min(a.z,b.z);
    if (m.w > 7.5 && m.w < 15.5) {
        vec3 control = m.xyz * 2. - .5 * (a.xyz + b.xyz);
        limit = max(limit, extent(control, radius, side));
        nearZ = min(nearZ,control.z);
    }
    vec2 bound = clamp(side * limit, -1., 1.);
    gl_Position = nearZ < radius ? vec4(bound, 0., 1.) : vec4(2.,2.,0.,1.);
}
