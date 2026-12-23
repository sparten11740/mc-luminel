#version 330

// The game's particle fragment shader on 1.21.1 for pieces of blocks and items, which show strong light as the wall
// they came from does (luminel:piece_light.glsl).

#moj_import <fog.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:piece_light.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec2 texCoord0;
in vec4 vertexColor;
in vec3 pastWhite;
in vec4 pieceColor;

out vec4 fragColor;

void main() {
    vec4 texel = texture(Sampler0, texCoord0) * ColorModulator;
    vec4 color = texel * vertexColor;
    if (color.a < 0.1) {
        discard;
    }
    color.rgb = luminelPieceColor(color.rgb, texel.rgb * pieceColor.rgb, pastWhite, pieceColor.a);
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
