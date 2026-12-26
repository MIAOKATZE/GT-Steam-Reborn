#version 120
varying vec4 face;
varying vec3 view;
varying float span;
void main() {
    gl_Position = ftransform();
    face = gl_Color;
    view = (gl_ModelViewMatrix * gl_Vertex).xyz;
    span = length(gl_Vertex.xyz);
}
