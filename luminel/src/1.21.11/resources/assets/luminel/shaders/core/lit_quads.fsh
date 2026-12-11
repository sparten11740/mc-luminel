#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Mods' quads, each sampling its texture or a white texel: the texture filtered premultiplied, times the corners'
// colors, faded by the game's fog as its lightning is unless the pipeline defines UNFOGGED. On 26.3 Stonecutter
// renames the imports to #include.

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D Sampler0;

//? if <26.3 {
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;
//?} else {
/*layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec2 texCoord0;
layout(location = 3) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;
*///?}

// A texel times its alpha, its place held inside the texture.
vec4 premultiplied(ivec2 at, ivec2 size) {
    vec4 texel = texelFetch(Sampler0, clamp(at, ivec2(0), size - 1), 0);
    return vec4(texel.rgb * texel.a, texel.a);
}

// The texture at uv, its four nearest texels premultiplied, then blended linearly, so a clear one adds nothing.
vec4 filtered(vec2 uv) {
    ivec2 size = textureSize(Sampler0, 0);
    vec2 at = clamp(uv * vec2(size), vec2(0.0), vec2(size)) - 0.5;
    ivec2 low = ivec2(floor(at));
    vec2 part = at - floor(at);
    return mix(mix(premultiplied(low, size), premultiplied(low + ivec2(1, 0), size), part.x),
        mix(premultiplied(low + ivec2(0, 1), size), premultiplied(low + ivec2(1, 1), size), part.x), part.y);
}

void main() {
    fragColor = filtered(texCoord0) * vertexColor * ColorModulator;
#ifndef UNFOGGED
    fragColor *= 1.0 - total_fog_value(sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart,
        FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd);
#endif
}
