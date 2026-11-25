#version 330

// The depth renderer's light shader shading whole the pixels the light kept at half the resolution cannot give, as
// putting it together marked them.
#define HALF_FILL

#moj_import <luminel:depth_lights_header.glsl>
