#version 330

// The depth renderer's light shader for a frame in which a light standing in for its block's own game light still
// fades.
#define STAND_IN
#define STAND_IN_FADING
#define SURFACE_PER_LIGHT

#moj_import <luminel:depth_lights_header.glsl>
