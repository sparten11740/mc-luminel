package dev.luminel.platform.neoforge.mixin;

import dev.luminel.render.HeldGizmos;
import java.util.List;
import net.minecraft.gizmos.SimpleGizmoCollector;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Says what a collection of the game's gizmos holds and last gave out ({@link HeldGizmos}), which no field or method of
 * its own says whole. Not required: should a field change, the second pass is drawn in every frame, as before.
 */
@Mixin(SimpleGizmoCollector.class)
abstract class GizmoCollectorMixin implements HeldGizmos {
    @Shadow
    @Final
    private List<SimpleGizmoCollector.GizmoInstance> gizmos;
    @Shadow
    @Final
    private List<SimpleGizmoCollector.GizmoInstance> temporaryGizmos;
    /** Whether the last drain gave any gizmo out. */
    @Unique
    private boolean luminel$drained;

    @Inject(method = "drainGizmos", require = 0, at = @At("RETURN"))
    private void luminel$drain(CallbackInfoReturnable<List<SimpleGizmoCollector.GizmoInstance>> callback) {
        luminel$drained = !callback.getReturnValue().isEmpty();
    }

    @Override
    public boolean luminel$holdsAny() {
        return !gizmos.isEmpty() || !temporaryGizmos.isEmpty();
    }

    @Override
    public boolean luminel$drainedAny() {
        return luminel$drained;
    }
}
