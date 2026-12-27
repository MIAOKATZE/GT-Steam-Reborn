#version 120
uniform int surface;
varying vec2 uv;
varying vec3 eye, metal;

void main() {
    uv = gl_MultiTexCoord0.xy;
    eye = (gl_ModelViewMatrix * gl_Vertex).xyz;
    metal = gl_Color.rgb;
    gl_Position = surface == 0 ? vec4(gl_Vertex.xy,0.,1.) : ftransform();
}
