#version 330

// The depth renderer's light shader keeping the light of every other pixel of every other row at half the resolution,
// for the sky path: a frame whose sky's light yields to the lights, no light standing in.
#define HALF_LIGHT
#define SKY_YIELD

#moj_import <luminel:depth_lights_header.glsl>
