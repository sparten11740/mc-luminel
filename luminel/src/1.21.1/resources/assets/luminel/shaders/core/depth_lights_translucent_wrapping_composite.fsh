#version 330

// The depth renderer's light shader putting together the light its second pass kept at half the resolution, shading
// whole the pixels it cannot give, a light's volume partial, a cell of it keeping its share by side.
#define TRANSLUCENT
#define HALF_COMPOSITE
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
