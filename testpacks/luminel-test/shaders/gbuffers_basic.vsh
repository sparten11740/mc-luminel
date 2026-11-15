#version 330 compatibility
// Untextured geometry (lines, the sky's colour): its vertex colour.

out vec4 tint;

void main() {
    gl_Position = ftransform();
    tint = gl_Color;
}
