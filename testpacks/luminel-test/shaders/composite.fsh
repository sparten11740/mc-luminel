#version 330 compatibility
#include "/lib/settings.glsl"
// The distance fog: each surface pixel drawn towards the fog's colour by how far it is from the camera, Luminel's light
// on it too, since the pack lit it before.

/*
const int colortex0Format = RGBA16F;
const int colortex2Format = RGBA16F;
const int colortex3Format = RGBA16F;
const int colortex4Format = RGBA16F;
*/

uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform mat4 gbufferProjectionInverse;

in vec2 texcoord;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 colour0;

void main() {
    vec3 scene = texture(colortex0, texcoord).rgb;
    float depth = texture(depthtex0, texcoord).r;
    if (depth < 1.0) {
        vec4 view = gbufferProjectionInverse * vec4(vec3(texcoord, depth) * 2.0 - 1.0, 1.0);
        float far = length(view.xyz / view.w);
        float fog = 1.0 - exp(-max(far - FOG_START, 0.0) / FOG_LENGTH);
        scene = mix(scene, FOG_COLOUR, fog);
    }
    colour0 = vec4(scene, 1.0);
}
