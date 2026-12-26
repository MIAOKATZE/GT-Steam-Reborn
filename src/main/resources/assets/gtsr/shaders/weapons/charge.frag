#version 120
// The spin clock and compression are independent so the latched core can keep orbiting.
varying vec2 point;
uniform float strength;
uniform float age;
uniform float critical;

float band(float d, float width) {
    return 1.0 - smoothstep(0.0, width, abs(d));
}

void main() {
    float q = clamp(strength, 0.0, 1.0);
    vec2 p = point;
    float r = length(p);
    if (r > 1.0) discard;
    float angle = atan(p.y, p.x + 0.00001);
    float spin = age * 2.4 + q * q * 4.8;
    float gate = smoothstep(0.04, 0.38, q);
    float core = 0.09 + 0.175 * q;
    float rim = r - core;
    float width = max(fwidth(r), 0.012);
    float inner = 1.0 - smoothstep(-width, width, rim);
    float outside = smoothstep(-width, 0.0, rim);
    vec3 cold = mix(vec3(0.17, 0.71, 1.0), vec3(0.73, 0.27, 1.0), critical);
    vec3 hot = mix(vec3(0.88, 1.0, 1.0), vec3(1.0, 0.84, 0.96), critical);
    float lens = angle - spin + 4.0 * r;
    float jet = 0.54 + 0.46 * sin(lens * 2.0);
    float glow = exp(-8.0 * abs(rim));
    float spiral = cos(3.0 * angle - 2.0 * spin + 16.0 * rim);
    float filaments = pow(max(0.0, spiral), 10.0) * outside * (1.0 - smoothstep(0.04, 0.72, rim));
    float coil = 0.72 - 0.24 * q + sin(lens * 3.0) * 0.024;
    float lock = band(r - coil, width + 0.012) * smoothstep(-0.46, 0.08, cos(3.0 * angle + spin));
    float edge = band(rim, width + 0.032);
    float bloom = outside * (glow * (0.47 + 0.2 * jet) + 0.52 * filaments + 0.66 * lock);
    float energy = clamp(bloom + 0.95 * edge, 0.0, 1.0);
    float alpha = max(inner, energy) * (1.0 - smoothstep(0.81, 1.0, r)) * gate;
    vec3 color = mix(vec3(0.018, 0.012, 0.052), cold, outside);
    color = mix(color, hot, clamp(edge + jet * 0.35 * glow + lock * 0.51, 0.0, 1.0));
    gl_FragColor = vec4(color, alpha);
}
