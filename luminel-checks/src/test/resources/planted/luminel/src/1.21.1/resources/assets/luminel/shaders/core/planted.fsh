#version 330

// Planted: a core shader of 1.21.1's, which Veil reads with every include of Luminel's it imports.
#define ROWS 12
#moj_import <luminel:planted_room.glsl>
#moj_import <luminel:planted_shared.glsl>
#moj_import <minecraft:fog.glsl>

layout(std140) uniform PlantedRows {
    ivec4 Frame[ROWS];
    vec4 Lights[MAX_LIGHTS * 4];
    mat4 Matrices[2];
    mat2x3 Wide[(ROWS + 4) * 2];
};

layout(std140) uniform PlantedLoose {
    float Lone; // planted: veil-uniform-block
    ivec4 One[1]; // planted: veil-uniform-block
    bool Flags[4]; // planted: veil-uniform-block
    uvec4 Unsigned[2]; // planted: veil-uniform-block
    vec4 Unknown[NOT_DEFINED]; // planted: veil-uniform-block
};

uniform sampler2D Sampler0;
uniform float FogStart;
const float LEAST = 1.0 / 32.0;
in vec2 texCoord0;
layout(location = 0) out vec4 fragColor;

vec3 shade(vec3 colour); // planted: veil-prototype

vec3 shade(vec3 colour) {
    return colour;
}

float pick(bool near, float a, float b) {
    return near ? a : b;
}

void main() {
    int at = 0;
    while (at < 4) { // planted: veil-while
        at++; // planted: veil-increment
    }
    if (at > 2) at--; // planted: veil-increment
    ++at; // planted: veil-increment
    at += 1;
    for (int light = 0; light < 4; light++) {
        at += light;
    }
    float x = float(at);
    float scaled = 2.0 * (x > 0.0 ? 1.0 : 0.0); // planted: veil-ternary
    float negated = -(x > 0.0 ? 1.0 : 0.0); // planted: veil-ternary
    float compared = (x > 0.0 ? 1.0 : 0.0) == 1.0 ? 1.0 : 0.0; // planted: veil-ternary
    float whole = x > 0.0 ? 1.0 : 0.0;
    float bracketed = (x > 0.0 ? 1.0 : 0.0);
    float argument = pick(x > 1.0, x > 2.0 ? 1.0 : 0.0, 0.0);
    float branch = x > 0.0 ? (x > 1.0 ? 2.0 : 1.0) : 0.0;
    vec4 built = vec4(shade(vec3(x)), x <= 0.0 ? 0.0 : 1.0);
    fragColor = built * (scaled + negated + compared + whole + bracketed + argument + branch + LEAST + FogStart);
}
