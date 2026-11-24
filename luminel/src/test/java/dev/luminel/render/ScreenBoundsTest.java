package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The screen as the projection the level is drawn through shows it: its slopes, and the lights wholly past one of its
 * sides left out, none that reaches into it, the view rolled as a hurt camera tilts it and shifted as the view bobs.
 */
class ScreenBoundsTest {
    /** The field of view, in degrees, and the screen's shape, as the game's projection takes them. */
    private static final float FOV = 70F;
    private static final float ASPECT = 16F / 9F;
    /** How closely a slope must match. */
    private static final float CLOSE = 1e-4F;
    /** The tilt the game gives a hurt camera at most, in degrees. */
    private static final float HURT_TILT = 14F;

    private static Matrix4f projection() {
        return new Matrix4f().perspective((float) Math.toRadians(FOV), ASPECT, 0.05F, 512F);
    }

    private static ScreenBounds screenOf(Matrix4fc projection) {
        ScreenBounds screen = new ScreenBounds();
        screen.take(projection);
        return screen;
    }

    @Test
    void theScreensSlopesAreItsFieldOfViewALittleWider() {
        ScreenBounds screen = screenOf(projection());
        float up = (float) Math.tan(Math.toRadians(FOV / 2));
        float across = up * ASPECT;
        assertEquals(-across - 2 * across * ScreenBounds.TILE_MARGIN, screen.leastX(), CLOSE);
        assertEquals(across + 2 * across * ScreenBounds.TILE_MARGIN, screen.mostX(), CLOSE);
        assertEquals(-up - 2 * up * ScreenBounds.TILE_MARGIN, screen.leastY(), CLOSE);
        assertEquals(up + 2 * up * ScreenBounds.TILE_MARGIN, screen.mostY(), CLOSE);
    }

    @Test
    void aLightWhollyPastASideIsLeftOutAndOneReachingIntoTheScreenKept() {
        ScreenBounds screen = screenOf(projection());
        Vector3f pastRight = new Vector3f(30, 0, -10);
        assertTrue(screen.outside(pastRight, pastRight, 2), "past the right side, its reach short of the screen");
        Vector3f besideRight = new Vector3f(15, 0, -10);
        assertFalse(screen.outside(besideRight, besideRight, 4), "just past the right side, its reach into the screen");
        Vector3f behindAbove = new Vector3f(0, 12, 2);
        assertTrue(screen.outside(behindAbove, behindAbove, 4), "above and behind the eye");
        Vector3f atTheEye = new Vector3f(1, 0, 1);
        assertFalse(screen.outside(atTheEye, atTheEye, 3), "reaching the eye");
        assertFalse(screen.outside(new Vector3f(30, 0, -10), new Vector3f(-30, 0, -10), 1),
            "a strip running across the view, its ends past both sides");
        assertTrue(screen.outside(new Vector3f(30, 0, -10), new Vector3f(40, 0, -5), 1),
            "a strip wholly past the right side");
        Vector3f anywhere = new Vector3f(0, 0, 50);
        assertFalse(new ScreenBounds().outside(anywhere, anywhere, 1), "none is left out while the screen is unknown");
    }

    @Test
    void aViewRolledAsAHurtCameraTiltsKeepsWhatItsCornersShow() {
        Matrix4f rolled = projection().rotateZ((float) Math.toRadians(HURT_TILT));
        Vector3f corner = new Vector3f();
        rolled.frustumCorner(Matrix4fc.CORNER_PXPYPZ, corner);
        Vector3f inCorner = corner.mul(20F / -corner.z).mul(0.95F, 0.95F, 1F);
        assertFalse(screenOf(rolled).outside(inCorner, inCorner, 0.5F), "the rolled view shows its corner");
        assertTrue(screenOf(projection()).outside(inCorner, inCorner, 0.5F), "which lies past the level view's side");
    }

    @Test
    void anEyeLiftedAsTheViewBobsMovesTheSides() {
        Vector3f justOverTheBottom = new Vector3f(0, -0.2F, -0.3F);
        assertFalse(screenOf(projection()).outside(justOverTheBottom, justOverTheBottom, 0.005F),
            "the level view shows a point just over its bottom edge, near the eye");
        assertTrue(screenOf(projection().translate(0.05F, -0.1F, 0F)).outside(justOverTheBottom, justOverTheBottom,
            0.005F), "which the eye lifted a tenth of a block no longer does");
    }
}
