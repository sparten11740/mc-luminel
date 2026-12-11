#version 330
//? if >=26.3
/*#extension GL_ARB_separate_shader_objects : require*/

// Mods' quads, each sampling its texture or a white texel: placed and fogged as the game's lightning shader places
// and fogs its quads (render.DepthLights.drawQuads). On 26.3 Stonecutter renames the imports to #include. No import
// may stand inside a `//? if` block here: the game expands an import even in a comment.

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

//? if <26.3 {
in vec3 Position;
in vec2 UV0;
in vec4 Color;

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;
//?} else {
/*layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec2 texCoord0;
layout(location = 3) out vec4 vertexColor;
*///?}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    texCoord0 = UV0;
    vertexColor = Color;
}
