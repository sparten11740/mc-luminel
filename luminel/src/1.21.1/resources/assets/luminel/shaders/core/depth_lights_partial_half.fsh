#version 330

// The depth renderer's light shader keeping the light of every other pixel of every other row at half the resolution, a
// light's volume partial.
#define HALF_LIGHT
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
