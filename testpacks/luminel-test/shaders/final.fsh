#version 330 compatibility
#include "/lib/settings.glsl"
// The picture shown: the fogged scene with the bloom's glow added, held to white and given the sRGB curve back.

uniform sampler2D colortex0;
uniform sampler2D colortex4;

in vec2 texcoord;

layout(location = 0) out vec4 shown;

void main() {
    vec3 scene = texture(colortex0, texcoord).rgb + texture(colortex4, texcoord).rgb * BLOOM_STRENGTH;
    shown = vec4(pow(clamp(scene, 0.0, 1.0), vec3(1.0 / GAMMA)), 1.0);
}
