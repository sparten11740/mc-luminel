#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// The game's particle fragment shader for pieces of blocks and items, which show strong light as the wall they came
// from does (luminel:piece_light.glsl). Improved transparency's layers keep the game's. On 26.3 Stonecutter renames the
// imports to #include.

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:piece_light.glsl>

uniform sampler2D Sampler0;

//? if <26.3 {
in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;
in vec3 pastWhite;
in vec4 pieceColor;

out vec4 fragColor;
//?} else {
/*layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec2 texCoord0;
layout(location = 3) in vec4 vertexColor;
layout(location = 4) in vec3 pastWhite;
layout(location = 5) in vec4 pieceColor;

layout(location = 0) out vec4 fragColor;
*///?}

void main() {
    vec4 texel = texture(Sampler0, texCoord0) * ColorModulator;
    vec4 color = texel * vertexColor;
    if (color.a < 0.1) {
        discard;
    }
    color.rgb = luminelPieceColor(color.rgb, texel.rgb * pieceColor.rgb, pastWhite, pieceColor.a);
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart,
        FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
