#version 120
varying vec4 coord;
uniform sampler2D profileTex;
varying vec2 uv;
varying vec4 ink;
varying float depth;

// Rows follow TechniqueLight. UVs run continuously from the leading edge to the end
// of a sweep. All secondary highlights are evaluated inside the same fragment.
void main() {
    float q = coord.x, side = coord.y, row = coord.z;
    float d = abs(side);
    float px = max(.003, fwidth(side));
    float focus = 1. - smoothstep(.08, .44, px);
    float core = 1. - smoothstep(.015, .113 + min(.2, .52 * px), d);
    float axis = 1. - abs(2.*q - 1.);
    vec4 shape = texture2D(profileTex, uv);
    float time = coord.w;
    vec3 hue = ink.rgb * shape.rgb;
    float flash = 0.;
    float line = 0.;
    if (row < 1.5) {
        // Pencil-thin reflected light with a travelling change in exposure.
        float peak = abs(fract(q * 1.3 + time * .039) - .5);
        flash = 1. - smoothstep(.01, .21, peak);
        line = core * (.2 + .45 * flash);
    } else if (row < 3.5) {
        float phase = q * 12. - time * .53;
        float wave = sin(phase);
        float tail = 1. - q;
        float width = row < 2.5 ? .34 + .09 * wave : .08 + q * .46;
        float film = 1. - smoothstep(.009, .068 + px * .48, abs(d - width));
        vec3 reflectance = side < 0. ? vec3(.81,.68,1.) : vec3(.7,.99,1.);
        if (row < 2.5) {
            // Concave and convex lips of a crown tooth have different colours.
            reflectance = side < 0. ? vec3(1.,.54,.17) : vec3(1.,.91,.58);
            flash = .34 + .66 * max(0., wave);
            line = (film * .41 + core * .56) * tail;
        } else {
            // Split the two edges of the mirror, leaving a narrow white optical axis.
            flash = 1. - smoothstep(.03,.38,abs(q-.18));
            line = (film * (.55 + .38 * wave) + core * .46) * tail;
        }
        hue = mix(hue, reflectance, focus * film * .8);
    } else if (row < 5.5) {
        flash = row < 4.5 ? axis * axis : 1. - smoothstep(.03,.52,q);
        line = core * flash;
    } else if (row < 6.5) {
        float vein = sin(q * 21. + .49 * time + 2.1 * side);
        float flow = fract(q * 2. - .058 * time);
        flash = max(0., vein) * flow;
        line = 1. - smoothstep(.022, .15 + px*.51, abs(side + .12 * vein));
        hue = mix(hue, vec3(1., .63, .09), .36 * flash);
    } else {
        float r2 = side*side + (2.*q-1.)*(2.*q-1.);
        float ring = .12 + .055 * sin(.19 * time);
        flash = 1. - smoothstep(.003, .09 + .35*px, abs(r2 - ring));
        line = 1. - smoothstep(.006,.065,r2);
    }
    float hot = clamp(line * (.74 + .33 * flash), 0., .91);
    vec3 color = mix(hue, vec3(1.,.98,.94), focus * hot);
    // No framebuffer copy or full-screen bloom. The atlas contains the soft outer lobe.
    float glow = shape.a * (1. + .27 * flash + .18 * hot) + focus * line * .12;
    float nearFade = smoothstep(.11, .92, depth);
    gl_FragColor = vec4(color, ink.a * min(1.,glow) * nearFade);
}
