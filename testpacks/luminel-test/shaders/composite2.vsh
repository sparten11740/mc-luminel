#version 330 compatibility
// A pass over the whole screen: where each pixel is on it.

out vec2 texcoord;

void main() {
    gl_Position = ftransform();
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
}
