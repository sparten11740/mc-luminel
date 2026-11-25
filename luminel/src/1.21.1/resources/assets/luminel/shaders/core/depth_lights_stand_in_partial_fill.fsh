#version 330

// The depth renderer's light shader shading whole the pixels the light kept at half the resolution cannot give, as
// putting it together marked them, for a frame with a light standing in for its block's own game light, a light's
// volume partial.
#define HALF_FILL
#define STAND_IN
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
