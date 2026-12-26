#version 120

uniform sampler2D atlas;
uniform sampler2D lightmap;
uniform float fogEnabled;

varying vec3 viewPosition;
varying vec4 tint;
varying vec2 atlasUV;
varying vec2 lightUV;

void main() {
    vec4 texel = texture2D(atlas, atlasUV);
    vec3 light = texture2D(lightmap, lightUV).rgb;
    vec3 rgb = texel.rgb * light * tint.rgb;
    float distanceToEye = length(viewPosition);
    // The local gradient comes from this texel's own shaded quad. No neighbouring atlas tile is sampled.
    vec3 normal = normalize(cross(dFdx(viewPosition), dFdy(viewPosition)));
    vec3 eye = -viewPosition / max(.001, distanceToEye);
    float relief = dot(texel.rgb, vec3(.299, .587, .114));
    float bevel = clamp(dFdx(relief) - dFdy(relief), -.17, .17);
    float fresnel = 1. - clamp(abs(dot(eye, normal)), 0., 1.);
    float nearWeight = 1. - smoothstep(12., 42., distanceToEye);
    float hot = smoothstep(.04, .29, tint.r - tint.b) * smoothstep(.55, .96, lightUV.x);
    float rim = fresnel * fresnel * (.28 + .72 * relief);
    // The folded slate catches cold light on the crest and at grazing angles.
    float crest = smoothstep(.06, .32, tint.b - tint.r) * smoothstep(.54, .86, lightUV.x);
    rgb += crest * vec3(.23, .81, .96) * (.038 + .23 * rim + .23 * max(0., bevel));
    rgb += nearWeight * ((.71 * bevel + .19 * rim) * rgb + hot * vec3(.28, .105, .018) * (.36 + rim));
    float fog = fogEnabled * clamp((distanceToEye - gl_Fog.start) * gl_Fog.scale, 0., 1.);
    // The same vertex coverage also works on the fixed pipeline. At the eye, blend per fragment so the
    // cut cannot expose a square tile boundary. Keep peripheral stone visible as it passes the player.
    float focus = smoothstep(.55, .94, abs(eye.z));
    float through = smoothstep(1.18 + focus, 2.94 + 1.24 * focus, distanceToEye);
    float coverage = mix(through, 1., smoothstep(.945, 1., tint.a));
    gl_FragColor = vec4(mix(rgb, gl_Fog.color.rgb, fog), texel.a * coverage);
}
