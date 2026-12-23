// How a piece of a block or an item shows strong light, the same on every version, so that it looks like the wall it
// came from. Imported after lighting.glsl.

// A piece's color: shown, its texture and tint by the light up to white, as any particle takes it, and past that the
// light left over (luminelParticleLight), screened in as on a wall of its own color. Where the game's light, its
// brightest channel, is too dim for a hue, a wall gives only its brightness (luminelOwnColor), and so does the piece.
vec3 luminelPieceColor(vec3 shown, vec3 own, vec3 past, float gameLight) {
    vec3 surface = luminelOwnColor(own * gameLight, vec3(gameLight), vec3(gameLight), 1.0,
        LuminelBlock(own, 0.0, 1.0, 1.0));
    return shown + luminelTogether(past * surface, vec3(0.0)) * (1.0 - shown);
}
