#version 330

// The depth renderer's light shader in the additive mode: the light's own colour, taking on some of a strongly
// coloured surface's colour while the surface term is on.
#define SHAPING 0

#moj_import <luminel:depth_lights.glsl>
