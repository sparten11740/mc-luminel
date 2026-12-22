#version 330

// The depth renderer's light shader for only the pixels the light detail keeps,
// for a frame in which a light standing in for its block's own game light still fades.
#define HALF_LIGHT
#define STAND_IN
#define STAND_IN_FADING

#moj_import <luminel:depth_lights_header.glsl>
