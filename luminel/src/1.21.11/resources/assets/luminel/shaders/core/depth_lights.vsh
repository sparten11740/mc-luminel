#version 330

#moj_import <luminel:lighting.glsl>

// The quad over the part of the screen some lights reach, one instance for each light in the lights' block: its
// corners from the light's volume, as the CPU worked it out, through the game's own projection, so the view bobbing
// moves the quad with its lights. Lights sharing a quad are drawn by the first one's instance, the others' left empty.
// Which lights the quad lights, and the projection's inverse, go on to the light shader unchanged across the quad.
// MAX_LIGHTS is defined by the pipeline.

// The game's own projection of the level, view bobbing and screen effects included, as its shaders name it.
layout(std140) uniform Projection {
    mat4 ProjMat;
};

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
    firstLight = light;
    lightCount = int(placing.z + 0.5);
    inverseProjection = inverse(ProjMat);
}
