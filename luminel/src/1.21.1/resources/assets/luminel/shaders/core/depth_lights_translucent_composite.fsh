#version 330

// The depth renderer's light shader putting together the light its second pass kept at half the resolution, shading
// whole the pixels it cannot give.
#define TRANSLUCENT
#define HALF_COMPOSITE

#moj_import <luminel:depth_lights_header.glsl>
