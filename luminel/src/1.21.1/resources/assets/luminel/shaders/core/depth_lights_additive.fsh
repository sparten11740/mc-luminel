#version 330

// The depth renderer's light shader in the additive mode: the light's own colour, taking on the surface's own colour,
// found with the game's lightmap and the grid of the game's light round the camera, and grown by what the surface
// showed, read from a copy of the scene.
#define SHAPING 0

#moj_import <luminel:depth_lights.glsl>
