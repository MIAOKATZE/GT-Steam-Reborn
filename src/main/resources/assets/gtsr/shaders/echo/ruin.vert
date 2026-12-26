#version 120

varying vec3 viewPosition;
varying vec4 tint;
varying vec2 atlasUV;
varying vec2 lightUV;

void main() {
    gl_Position = ftransform();
    viewPosition = (gl_ModelViewMatrix * gl_Vertex).xyz;
    atlasUV = gl_MultiTexCoord0.xy;
    lightUV = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    tint = gl_Color;
}
