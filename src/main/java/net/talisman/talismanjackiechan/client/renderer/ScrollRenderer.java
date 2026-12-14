package net.talisman.talismanjackiechan.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.talisman.talismanjackiechan.TalismanJackiechanMod;
import net.talisman.talismanjackiechan.entity.ScrollProjectileEntity;
import org.joml.Matrix4f;

public class ScrollRenderer extends EntityRenderer<ScrollProjectileEntity> {

    private static final ResourceLocation TEX =
            new ResourceLocation(TalismanJackiechanMod.MODID, "textures/entity/scroll_projectile.png");

    public ScrollRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(ScrollProjectileEntity entity) {
        return TEX;
    }

    @Override
    public void render(ScrollProjectileEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);

        if (entity.getScrollType() != ScrollProjectileEntity.ScrollType.ENERGY) {
            return;
        }
        if (!(entity.getOwner() instanceof LivingEntity owner) || !owner.isAlive()) {
            return;
        }

        Vec3 eye = owner.getEyePosition(partialTicks);
        float oYaw = Mth.rotLerp(partialTicks, owner.yRotO, owner.getYRot());
        float oPitch = Mth.lerp(partialTicks, owner.xRotO, owner.getXRot());

        double rx = Mth.lerp(partialTicks, entity.xOld, entity.getX());
        double ry = Mth.lerp(partialTicks, entity.yOld, entity.getY());
        double rz = Mth.lerp(partialTicks, entity.zOld, entity.getZ());

        poseStack.pushPose();

        poseStack.translate(eye.x - rx, eye.y - ry, eye.z - rz);

        poseStack.mulPose(Axis.YP.rotationDegrees(-oYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(oPitch));

        VertexConsumer consumer = buffer.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();

        float length = 30.0f;
        float width = 0.15f;
        float r = 0.2f, g = 1.0f, b = 0.3f, a = 1.0f;

        renderFace(consumer, matrix, length, width, r, g, b, a, true);
        renderFace(consumer, matrix, length, width, r, g, b, a, false);

        poseStack.popPose();
    }

    private void renderFace(VertexConsumer consumer, Matrix4f matrix, float length, float width,
                            float r, float g, float b, float a, boolean isVertical) {
        float x1 = isVertical ? -width : 0;
        float y1 = isVertical ? 0 : -width;
        float x2 = isVertical ? width : 0;
        float y2 = isVertical ? 0 : width;

        consumer.vertex(matrix, x1, y1, 0).color(r, g, b, a).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x2, y2, 0).color(r, g, b, a).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x2, y2, length).color(r, g, b, 0.2f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x1, y1, length).color(r, g, b, 0.2f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();

        consumer.vertex(matrix, x1, y1, length).color(r, g, b, 0.2f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x2, y2, length).color(r, g, b, 0.2f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x2, y2, 0).color(r, g, b, a).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
        consumer.vertex(matrix, x1, y1, 0).color(r, g, b, a).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).endVertex();
    }
}