#version 120
uniform vec4 cuts[3];
uniform vec3 clock;
varying vec4 lip[3];
varying vec2 uv;

void main() {
    uv = gl_MultiTexCoord0.xy;
    mat4 m = gl_ModelViewProjectionMatrix;
    vec2 aspect = vec2(clock.z,1.);
    for (int i=0;i<3;i++) {
        vec4 c = m*vec4(cuts[i].x,.38,cuts[i].y,1.);
        vec4 d = m*vec4(cuts[i].z,0.,cuts[i].w,0.);
        // For the transverse fault, project the direction in homogeneous coordinates.
        // An endpoint can pass behind the viewer while the fault is still visible.
        vec2 axis = i==2 ? d.xy*c.w-c.xy*d.w : vec2(i==0 ? .49 : -.72,1.);
        axis = normalize(axis*aspect + vec2(.00001));
        vec2 pivot = c.xy*aspect / max(.15,c.w);
        lip[i] = vec4(axis, dot(pivot,vec2(axis.y,-axis.x)), smoothstep(.1,2.,c.w));
    }
    vec4 nearPlane = gl_ProjectionMatrix*vec4(0.,0.,-4.,1.);
    gl_Position = vec4(gl_Vertex.xy,nearPlane.z/max(.001,nearPlane.w),1.);
}
