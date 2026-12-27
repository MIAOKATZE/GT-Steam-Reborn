#version 120
uniform vec2 clock;
varying vec4 coord;
varying vec2 uv;
varying vec4 ink;
varying float depth;

void main() {
    gl_Position = ftransform();
    uv = gl_MultiTexCoord0.st;
    // Keep the atlas texel centres and the analytic core on the same axis.
    float row = floor(uv.y * 8.);
    coord = vec4((uv.x * 128. - .5) / 127., (uv.y * 8. - row - .5) * (64./29.), row, clock.x);
    ink = gl_Color;
    depth = -(gl_ModelViewMatrix * gl_Vertex).z;
}
