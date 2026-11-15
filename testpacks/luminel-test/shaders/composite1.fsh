#version 330 compatibility
#include "/lib/settings.glsl"
// The bloom's bright parts: how far each pixel shines past the threshold.

uniform sampler2D colortex0;

in vec2 texcoord;

/* RENDERTARGETS: 2 */
layout(location = 0) out vec4 colour2;

void main() {
    colour2 = vec4(max(texture(colortex0, texcoord).rgb - BLOOM_THRESHOLD, 0.0), 1.0);
}
