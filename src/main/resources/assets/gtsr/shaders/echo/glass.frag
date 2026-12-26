#version 120
uniform sampler2D skin;
uniform vec2 clock;
varying vec2 uv;
varying vec4 tint;
varying float edge;
void main() {
    vec4 texel = texture2D(skin, uv);
    if (texel.a < 0.1) discard;
    float fade = clock.y;
    float stripe = sin(gl_FragCoord.y * 1.75 - clock.x * 0.85);
    float sweep = smoothstep(0.70, 1.0, sin(gl_FragCoord.y * 0.053 + clock.x * 0.47));
    float cut = 1.0 - smoothstep(0.0, 4.0, abs(clock.x - 48.0));
    vec3 rim = vec3(0.61, 0.92, 1.0);
    vec3 base = mix(vec3(0.28, 0.31, 0.54), texel.rgb, 0.50 + 0.48 * fade);
    base += rim * (0.24 + edge * 0.63 + sweep * 0.4 + stripe * 0.12);
    gl_FragColor = vec4(mix(base, vec3(1.0, 0.64, 0.42), cut), tint.a * (0.9 + 0.1 * stripe));
}
