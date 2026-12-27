#version 120
varying vec3 local, cameraSpace;
varying vec2 sheet;
varying vec4 ink;

void main() {
    local = gl_Vertex.xyz;
    cameraSpace = (gl_ModelViewMatrix * gl_Vertex).xyz;
    sheet = gl_MultiTexCoord0.st;
    ink = gl_Color;
    gl_Position = ftransform();
}
