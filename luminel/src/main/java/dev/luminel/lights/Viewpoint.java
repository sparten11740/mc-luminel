package dev.luminel.lights;

/**
 * Where a frame is seen from, as the registry chooses its lights: the camera's position in world blocks, how far
 * between two ticks the frame falls, how far the game draws the world, in blocks, beyond which no light matters, and
 * what the camera can see, by which the lights in sight are ranked first.
 *
 * @param x            the camera's position in world blocks
 * @param y            the camera's position in world blocks
 * @param z            the camera's position in world blocks
 * @param partialTick  how far the frame falls between the last tick and the next, from 0 to 1
 * @param viewDistance how far the game draws the world, in blocks
 * @param sight        what the camera can see
 */
public record Viewpoint(double x, double y, double z, float partialTick, double viewDistance, Sight sight) {
}
