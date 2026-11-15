#version 330 compatibility
#include "/lib/settings.glsl"
// Untextured geometry, unlit: its colour made linear.

in vec4 tint;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 colour0;

void main() {
    colour0 = vec4(pow(tint.rgb, vec3(GAMMA)), tint.a);
}
