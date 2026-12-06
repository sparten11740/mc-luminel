#version 330 compatibility
// Untextured geometry (lines, the sky's color): its vertex color.

out vec4 tint;

void main() {
    gl_Position = ftransform();
    tint = gl_Color;
}
