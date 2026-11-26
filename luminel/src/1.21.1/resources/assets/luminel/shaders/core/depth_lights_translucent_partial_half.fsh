#version 330

// The depth renderer's light shader for its second pass, keeping the light of every other pixel of every other row at
// half the resolution, a light's volume partial.
#define TRANSLUCENT
#define HALF_LIGHT
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
