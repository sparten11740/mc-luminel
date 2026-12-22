#version 330

// The depth renderer's light shader for only the pixels the light detail keeps,
// for the sky path: a frame whose sky's light yields to the lights, no light standing in, a light's volume partial.
#define HALF_LIGHT
#define SKY_YIELD
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
