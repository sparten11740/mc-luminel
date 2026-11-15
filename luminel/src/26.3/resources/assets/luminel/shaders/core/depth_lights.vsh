#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:projection.glsl>
#include <luminel:lighting.glsl>

// The quad over the part of the screen some lights reach, one instance for each light in the lights' block: its
// corners from the light's volume, as the CPU worked it out, through the game's own projection, so the view bobbing
// moves the quad with its lights. Lights sharing a quad are drawn by the first one's instance, the others' left empty.
// Which lights the quad lights, and the projection's inverse, go on to the light shader unchanged across the quad.
// MAX_LIGHTS is defined by the pipeline. The draw starts at instance 0, so an instance's number is its light's whether
// or not the device counts the first instance in it.

layout(std140) uniform LuminelVolumes {
    // Two vec4s a light, in the light's place, packed as luminel:lighting.glsl says.
    vec4 Volumes[MAX_LIGHTS * 2];
};

// The first light the quad lights, in the lights' block, and how many from it on.
layout(location = 0) flat out int firstLight;
layout(location = 1) flat out int lightCount;
layout(location = 2) flat out mat4 inverseProjection;

void main() {
    int light = gl_InstanceIndex;
    vec4 placing = Volumes[light * 2 + 1];
    gl_Position = luminelQuadCorner(gl_VertexIndex, Volumes[light * 2], placing, ProjMat);
    firstLight = light;
    lightCount = int(placing.z + 0.5);
    inverseProjection = inverse(ProjMat);
}
