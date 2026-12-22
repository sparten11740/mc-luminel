#version 330

// The depth renderer's light shader for only the pixels the light detail keeps,
// for a frame with a light standing in for its block's own game light.
#define HALF_LIGHT
#define STAND_IN

#moj_import <luminel:depth_lights_header.glsl>
