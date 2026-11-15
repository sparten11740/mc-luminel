#version 330

#moj_import <luminel:lighting.glsl>
#moj_import <luminel:depth_lights_room.glsl>

// The depth renderer's vertex shader on 1.21.1: the quad over the part of the screen some lights reach, one instance
// for each light in the lights' block, drawn from no vertices at all: its corners from the light's volume, as the CPU
// worked it out, through the game's projection, so the view bobbing moves the quad with its lights. Lights sharing a
// quad are drawn by the first one's instance, the others' left empty. Which lights the quad lights, and the
// projection's inverse, go on to the light shader unchanged across the quad.

// The game's projection of the level, view bobbing and screen effects included, as its shaders name it.
uniform mat4 ProjMat;

layout(std140) uniform LuminelVolumes {
    // Two vec4s a light, in the light's place, packed as luminel:lighting.glsl says.
    vec4 Volumes[MAX_LIGHTS * 2];
};

// The first light the quad lights, in the lights' block, and how many from it on.
flat out int firstLight;
flat out int lightCount;
flat out mat4 inverseProjection;

void main() {
    int light = gl_InstanceID;
    vec4 placing = Volumes[light * 2 + 1];
    gl_Position = luminelQuadCorner(gl_VertexID, Volumes[light * 2], placing, ProjMat);
    // Set on the plane between the clip planes, where it lands on the same pixels: 1.21.1's far plane lies only four
    // times the view distance out, which a long segment running away from the camera can reach past, and depth is
    // neither tested nor read from the quad.
    gl_Position.z = 0.0;
    firstLight = light;
    lightCount = int(placing.z + 0.5);
    inverseProjection = inverse(ProjMat);
}
