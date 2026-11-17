#version 330

// The vertex shader of the hand's lightmap on 1.21.1 (render.HandLight): one triangle over the whole target, from no
// vertices.

void main() {
    vec2 corner = vec2(gl_VertexID == 1 ? 2.0 : 0.0, gl_VertexID == 2 ? 2.0 : 0.0);
    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
}
