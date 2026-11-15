#version 330 compatibility
#include "/lib/settings.glsl"
#include "/lib/luminel.glsl"
// Lit as the game lights it, in linear light: the surface's colour times its light, which is the game's lightmap (sky
// and block light) plus Luminel's lights, added on the block-light line as the contract asks.

uniform sampler2D gtexture;
uniform sampler2D lightmap;

in vec2 texcoord;
in vec2 lightcoord;
in vec4 tint;
in vec3 playerPos;
in vec3 worldNormal;

/* RENDERTARGETS: 0 */
layout(location = 0) out vec4 colour0;

void main() {
    vec4 albedo = texture(gtexture, texcoord) * tint;
    if (albedo.a < 0.1) {
        discard;
    }
    vec3 light = pow(texture(lightmap, lightcoord).rgb, vec3(GAMMA));
    light += luminelLight(playerPos, normalize(worldNormal)) * LUMINEL_BLOCKLIGHT_SCALE;
    colour0 = vec4(pow(albedo.rgb, vec3(GAMMA)) * light, albedo.a);
}
