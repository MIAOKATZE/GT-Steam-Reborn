#version 120
uniform vec2 clock;
varying vec4 face;
varying vec3 view;
varying float span;
void main() {
    vec3 n = normalize(cross(dFdx(view), dFdy(view)));
    vec3 v = normalize(-view);
    float rim = pow(1.0 - min(abs(dot(n, v)), 1.0), 2.0);
    float light = abs(dot(n, normalize(vec3(0.53, 0.79, 0.27))));
    float blade = smoothstep(0.40, 0.95, face.b);
    float roll = smoothstep(0.35, 1.0, sin(2.4 * span + min(75.0, clock.x) * 0.37));
    float glint = exp(-6.0 * abs(span - (107.5 - clock.x) * 0.88));
    vec3 frost = vec3(0.46, 0.89, 1.0);
    vec3 base = face.rgb * (0.69 + light * 0.44 + blade * 0.21);
    base += frost * ((0.18 + 0.44 * blade) * rim + 0.19 * blade * roll + glint * 0.62);
    gl_FragColor = vec4(mix(base, vec3(0.93, 1.0, 1.0), clock.y * 0.76), face.a);
}
