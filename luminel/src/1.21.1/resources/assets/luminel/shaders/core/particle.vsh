#version 330

// The game's particle vertex shader on 1.21.1 with Luminel's lights added to each particle's light
// (luminel:particle_light.glsl), which the game's own particle fragment shader follows (render.ParticleLights).

#moj_import <fog.glsl>
#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:game_light_grid.glsl>
#moj_import <luminel:light_blocks.glsl>
#moj_import <luminel:particle_light.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in ivec2 UV2;

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vertexDistance = fog_distance(Position, FogShape);
    texCoord0 = UV0;
    vec3 view = (ModelViewMat * vec4(Position, 1.0)).xyz;
    vertexColor = Color * luminelParticleLight(texelFetch(Sampler2, UV2 / 16, 0), Position, view,
        float(UV2.x) / float(LUMINEL_LIGHT_LEVELS));
}
