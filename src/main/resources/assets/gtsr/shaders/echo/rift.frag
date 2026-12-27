#version 120
uniform sampler2D scene;
uniform vec3 clock;
varying vec4 lip[3];
varying vec2 uv;

void main() {
    vec2 aspect = vec2(clock.z,1.), p = (uv*2.-1.)*aspect;
    vec2 offset = vec2(0.);
    float t = clock.x*.05, hollow = 0., light = 0.;
    for (int i=0;i<3;i++) {
        vec2 axis = lip[i].xy, n = vec2(axis.y,-axis.x);
        float s = dot(p,axis), force = clock.y*lip[i].w;
        float d = dot(p,n)-lip[i].z + .004*(sin(21.*s+t)+.72*cos(57.*s-2.*t))
            + .002*sin(82.*s+t)+.0016*sin(124.*s-t);
        float edge = abs(d)-force*(.012+.004*sin(17.*s+t)+.005*cos(5.*s-t));
        float aa = max(.001, fwidth(d)*.65);
        hollow = max(hollow,force*(1.-smoothstep(-aa,aa,edge)));
        light += force*(.85*exp(-abs(edge)*355.)+.24*exp(-abs(edge)*53.));
        offset += force*sign(d)*(axis*(.036+.014*float(i))+n*.013)/aspect;
    }
    // Compress the last few texels to avoid smearing the viewport edges.
    vec2 gap = mix(uv,1.-uv,step(vec2(0.),offset));
    vec2 sampleUV = uv+offset*(1.-exp(-.94*gap/max(abs(offset),vec2(.00001))));
    vec3 world = texture2D(scene,sampleUV).rgb;
    vec3 color = mix(world,vec3(.004,.018,.027),hollow)+vec3(.65,1.,1.)*light;
    gl_FragColor = vec4(color,1.);
}
