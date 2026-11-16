package dev.luminel.examples;

/**
 * A stand-in for Create's contraption entity, with the transform its renderer draws the blocks by, named as Create
 * names it: here a turn about the middle of the origin block, as a bearing's.
 */
class AbstractContraptionEntity extends Entity {
    /** How far the contraption has turned about the vertical, in degrees. */
    float turned;

    public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
        matrixStack.last().pose().translate(0.5F, 0.5F, 0.5F).rotateY((float) Math.toRadians(turned))
            .translate(-0.5F, -0.5F, -0.5F);
    }
}
