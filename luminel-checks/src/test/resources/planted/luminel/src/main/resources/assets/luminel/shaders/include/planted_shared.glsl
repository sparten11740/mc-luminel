// Planted: a shared include 1.21.1's shader imports, so Veil reads it too.
float later(float x) {
    float y = x;
    y++; // planted: veil-increment
    return y;
}
