#version 330

// The depth renderer's light shader putting together the light kept at half the resolution, shading whole the pixels it
// cannot give, a light's volume partial.
#define HALF_COMPOSITE
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
