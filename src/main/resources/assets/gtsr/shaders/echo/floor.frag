#version 120

uniform int motif;   // BossFieldMesh.Style
uniform vec2 clock;  // strike seconds, countdown progress
uniform vec3 accent;
varying vec2 p;
varying vec4 ink;
float aa;

float stroke(float d, float width) {
    return 1.0 - smoothstep(width - aa, width + aa, abs(d));
}

// Offset steel plates split along a stepped fault. Only the fracture carries the hot pulse.
float foundry() {
    float cut = abs(fract(p.x * .5) - .5);
    float fault = p.y + .82 * abs(cut - .18) + .30 * cut;
    float seam = mod(fault, 1.7) - .85;
    float joint = mod(p.x + floor((fault + .85) / 1.7), 2.0) - 1.0;
    float rivet = stroke(abs(joint) - .15, .046) * stroke(abs(seam) - .23, .046);
    float pulse = .5 + .5 * cos(2.5 * p.x - 5.0 * clock.x);
    return max(.28 * stroke(joint, .034) + .51 * rivet, stroke(seam, .04 + .025 * pulse) * (.45 + .55 * pulse)
        + .19 * stroke(seam - .14, .025));
}

// Nearest centre in a staggered hexagonal lattice, with breathing nuclei.
float hive() {
    vec2 cell = vec2(1.4, 2.42487);
    vec2 a = mod(p + .5 * cell, cell) - .5 * cell;
    vec2 b = mod(p, cell) - .5 * cell;
    vec2 q = dot(a, a) < dot(b, b) ? a : b;
    float edge = max(abs(q.x), dot(abs(q), vec2(.5, .8660254)));
    float breath = .5 + .5 * sin(3.4 * clock.x + dot(p - q, vec2(1.0, .8)));
    return .52 * stroke(.7 - edge, .025) + (.36 + .48 * breath) * stroke(length(q), .09 + .08 * breath);
}

// Double lozenge filigree with alternating gilt keystones.
float royal() {
    vec2 q = abs(mod(p + 1.2, 2.4) - 1.2);
    float d = q.x + q.y;
    float gleam = .5 + .5 * sin(3.0 * clock.x - dot(p, vec2(.8, -.8)));
    return .48 * stroke(d - 1.2, .038) + .28 * stroke(d - .99, .023)
        + (.53 + .44 * gleam) * stroke(q.x * 1.5 + q.y, .28);
}

// Counter-running timelines reverse mid-cast. All marks are linear, even on point strikes.
float mirror() {
    float row = floor((p.y + .8) / 1.6);
    float across = abs(p.y - row * 1.6);
    float along = p.x * (2.0 * mod(row, 2.0) - 1.0) - 4.0 * clock.y * (1.0 - clock.y);
    float tick = mod(along + 1.2, 2.4) - 1.2;
    float heading = 1.0 - 2.0 * smoothstep(.43, .57, clock.y);
    float hand = stroke(tick + .78 * across * heading, .048) * stroke(across, .46);
    float scale = stroke(mod(along + .3, .6) - .3, .028) * stroke(across, .21);
    return max(.85 * hand, max(.44 * scale, .22 * stroke(across, .025)));
}

// Sliding courses of right-angle inlays, staggered by half a tile.
float court() {
    float row = floor((p.y + 1.1) / 2.2);
    float slide = .34 * sin(2.3 * clock.x + row * 2.1);
    vec2 q = mod(p + vec2(1.1 * row + slide, 0.0) + 1.1, 2.2) - 1.1;
    vec2 corner = abs(q);
    float d = max(corner.x, corner.y);
    float inset = stroke(d - .82, .046) * smoothstep(.23 - aa, .23 + aa, min(corner.x, corner.y));
    return .26 * stroke(d - 1.1, .028) + .78 * inset + .36 * stroke(max(abs(q.x - slide), abs(q.y)), .16);
}

void main() {
    vec2 pixel = fwidth(p);
    float span = max(pixel.x, pixel.y);
    aa = max(.001, .55 * span);
    // Fade the engraving at grazing angles before the repeat can alias. Preserve the base warning.
    float detail = 1.0 - smoothstep(.055, .24, span);
    float mark = 0.0;
    if (detail > 0.0) {
        if (motif == 0) mark = foundry();
        else if (motif == 1) mark = hive();
        else if (motif == 2) mark = royal();
        else if (motif == 3) mark = mirror();
        else mark = court();
    }
    float light = clamp(mark, 0.0, 1.0) * detail * (.76 + .24 * clock.y);
    gl_FragColor = vec4(mix(ink.rgb, accent, light), ink.a + .29 * light);
}
