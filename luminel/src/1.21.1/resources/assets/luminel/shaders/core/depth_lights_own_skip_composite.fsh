#version 330

// The depth renderer's light shader putting together the light kept at half the resolution, marking the pixels it
// cannot give, and letting go those on a light's own block the fill would write as shown.
#define HALF_COMPOSITE
#define OWN_SKIP

#moj_import <luminel:depth_lights_header.glsl>
