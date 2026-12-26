#version 120

varying vec2 uv;
varying vec4 tint;
varying float edge;
void main() {
    gl_Position = ftransform();
    uv = gl_MultiTexCoord0.st;
    tint = gl_Color;
    edge = 1.0 - abs(normalize(gl_NormalMatrix * gl_Normal).z);
}
