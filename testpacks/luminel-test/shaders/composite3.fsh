#version 330 compatibility
#include "/lib/settings.glsl"
#include "/lib/blur.glsl"
// The bloom blurred up and down.

const bool colortex3MipmapEnabled = true;

uniform sampler2D colortex3;
uniform float aspectRatio;

in vec2 texcoord;

/* RENDERTARGETS: 4 */
layout(location = 0) out vec4 colour4;

void main() {
    colour4 = vec4(blur(colortex3, texcoord, vec2(0.0, 1.0), aspectRatio), 1.0);
}
