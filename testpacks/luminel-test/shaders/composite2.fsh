#version 330 compatibility
#include "/lib/settings.glsl"
#include "/lib/blur.glsl"
// The bloom blurred across.

const bool colortex2MipmapEnabled = true;

uniform sampler2D colortex2;
uniform float aspectRatio;

in vec2 texcoord;

/* RENDERTARGETS: 3 */
layout(location = 0) out vec4 colour3;

void main() {
    colour3 = vec4(blur(colortex2, texcoord, vec2(1.0, 0.0), aspectRatio), 1.0);
}
