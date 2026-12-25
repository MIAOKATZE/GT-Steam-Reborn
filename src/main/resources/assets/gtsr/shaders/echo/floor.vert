#version 120

uniform vec2 origin;
varying vec2 p;
varying vec4 ink;

void main() {
    gl_Position = ftransform();
    p = gl_Vertex.xz - origin;
    ink = gl_Color;
}
