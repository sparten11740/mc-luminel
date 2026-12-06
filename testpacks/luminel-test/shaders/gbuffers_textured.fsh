#version 330 compatibility
#include "/lib/settings.glsl"
// Textured geometry the game leaves unlit: its texture times its color, made linear.

uniform sampler2D gtexture;

in vec2 texcoord;
in vec4 tint;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 color0;

void main() {
    vec4 albedo = texture(gtexture, texcoord) * tint;
    if (albedo.a < 0.1) {
        discard;
    }
    color0 = vec4(pow(albedo.rgb, vec3(GAMMA)), albedo.a);
}
