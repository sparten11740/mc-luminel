/**
 * Test a Luminel integration without starting Minecraft. Add {@code dev.luminel:luminel-api-testkit} to the
 * test classpath at the same version as the API. Both packages share the 1.x compatibility promise.
 * The kit works with any test framework.
 *
 * <p>Start a fresh session before each test and run tests sequentially. The thread that calls
 * {@link dev.luminel.testkit.TestLuminel#start()} acts as the client thread for that session. Set a renderer
 * status and run the code that places your lights. Advance a frame to check visibility or tick the clock
 * to exercise leases.
 *
 * <p>This example uses Java assertions. Enable them with {@code -ea} or use your test framework's assertions.
 *
 * <pre>{@code
 * TestLuminel kit = TestLuminel.start().status(TestLuminel.Status.ownRenderer());
 * LightGroup lamp = LuminelApi.owner("mymod").newGroup().lease(20);
 * lamp.set(PointLight.at(4.5, 64.5, -1.5));
 * kit.frame();
 * assert lamp.drawn(0);
 * kit.tick(20);
 * assert kit.lights(lamp).isEmpty();
 * }</pre>
 *
 * <p>See {@link dev.luminel.testkit.TestLuminel} for the differences between simulated and in-game frames.
 */
package dev.luminel.testkit;
