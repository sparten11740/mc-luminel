#version 330

// The depth renderer's vertex shader on 1.21.1: the corners of a screen-filling quad, given from 0 to 1 as the game's
// blit gives them, to clip space. The light shader reads its pixel from gl_FragCoord, so nothing more is passed on.

in vec3 Position;

void main() {
    gl_Position = vec4(Position.xy * 2.0 - 1.0, 0.0, 1.0);
}
