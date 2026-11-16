package dev.luminel.examples;

/**
 * A stand-in for the entity of a moving contraption of Create's, with the member the examples call, named as Create
 * names it: the transform its renderer draws the contraption's blocks by, here a turn about the middle of the block
 * at its origin, as a bearing's is.
 */
class AbstractContraptionEntity extends Entity {
    /** How far the contraption has turned about the vertical, in degrees. */
    float turned;

    public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
        matrixStack.last().pose().translate(0.5F, 0.5F, 0.5F).rotateY((float) Math.toRadians(turned))
            .translate(-0.5F, -0.5F, -0.5F);
    }
}
