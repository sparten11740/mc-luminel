#version 330

// The depth renderer's light shader in the additive mode: the light's own colour, grown by what the surface showed,
// read from a copy of the scene.
#define SHAPING 0

#moj_import <luminel:depth_lights.glsl>
