#version 330

// The depth renderer's light shader putting together the light kept at half the resolution, marking the pixels it
// cannot give.
#define HALF_COMPOSITE

#moj_import <luminel:depth_lights_header.glsl>
