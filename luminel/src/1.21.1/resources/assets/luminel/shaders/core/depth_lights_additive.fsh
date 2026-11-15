#version 330

// The depth renderer's light shader in the additive mode: the light's own colour, taking on some of a coloured
// surface's own colour, found with the game's lightmap, and grown by what the surface showed, read from a copy of the
// scene.
#define SHAPING 0

#moj_import <luminel:depth_lights.glsl>
