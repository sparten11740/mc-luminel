#version 330

// The depth renderer's light shader for a frame with a light standing in for its block's own game light, a light's
// volume holding open boxes.
#define STAND_IN
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
