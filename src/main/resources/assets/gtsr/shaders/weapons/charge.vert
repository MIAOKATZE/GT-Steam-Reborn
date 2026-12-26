#version 120
varying vec2 point;
void main() {
    point = 2.0 * gl_MultiTexCoord0.xy - 1.0;
    gl_Position = ftransform();
}
