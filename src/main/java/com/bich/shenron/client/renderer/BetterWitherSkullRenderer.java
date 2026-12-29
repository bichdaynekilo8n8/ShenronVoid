package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
final class BetterWitherSkullRenderer extends EntityRenderer<WitherSkull> {
   private static final ResourceLocation WITHER_INVULNERABLE_LOCATION = ResourceLocation.fromNamespaceAndPath(
      "shenronvoid", "textures/entity/guardians/wither/wither_invulnerable.png"
   );
   private static final ResourceLocation WITHER_LOCATION = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/entity/guardians/wither/wither.png");
   private static final ResourceLocation GLOW_LOCATION = ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/entity/guardians/wither/wither_glow.png");
   private static final ResourceLocation AURA_LOCATION = ResourceLocation.fromNamespaceAndPath(
      "shenronvoid", "textures/entity/guardians/wither/dangerous_wither_skull_aura.png"
   );
   private final BetterWitherSkullModel model;
   private final BetterWitherSkullModel modelDangerous;

   public BetterWitherSkullRenderer(Context pContext) {
      super(pContext);
      this.model = new BetterWitherSkullModel(BetterWitherSkullModel.createBodyLayer().bakeRoot());
      this.modelDangerous = new BetterWitherSkullModel(BetterWitherSkullModel.createBodyLayerDangerous().bakeRoot());
   }

   protected int getBlockLightLevel(WitherSkull pEntity, BlockPos pPos) {
      return 15;
   }

   public void render(WitherSkull pEntity, float pEntityYaw, float pPartialTicks, PoseStack pPoseStack, MultiBufferSource pBuffer, int pPackedLight) {
      pPoseStack.pushPose();
      float f = pEntity.tickCount + pPartialTicks;
      pPoseStack.scale(-1.0F, -1.0F, 1.0F);
      pPoseStack.translate(0.0F, -1.501F, 0.0F);
      BetterWitherSkullModel betterwitherskullmodel = pEntity.isDangerous() ? this.modelDangerous : this.model;
      betterwitherskullmodel.setupAnim(pEntity, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
      betterwitherskullmodel.renderToBuffer(
         pPoseStack, pBuffer.getBuffer(betterwitherskullmodel.renderType(this.getTextureLocation(pEntity))), pPackedLight, OverlayTexture.NO_OVERLAY, -1
      );
      if (!ShaderPackState.shadowPass()) betterwitherskullmodel.renderToBuffer(pPoseStack, pBuffer.getBuffer(RenderType.eyes(GLOW_LOCATION)), pPackedLight, OverlayTexture.NO_OVERLAY, -1);
      if (pEntity.isDangerous() && !ShaderPackState.shadowPass()) {
         pPoseStack.translate(0.0F, -0.3F, 0.0F);
         pPoseStack.scale(1.25F, 1.25F, 1.25F);
         betterwitherskullmodel.renderToBuffer(
            pPoseStack,
            pBuffer.getBuffer(RenderType.energySwirl(AURA_LOCATION, this.xOffset(f) % 1.0F, f * 0.03F % 1.0F)),
            pPackedLight,
            OverlayTexture.NO_OVERLAY,
            -1
         );
      }

      pPoseStack.popPose();
      var eye = BossCombatVfx.eye(pEntity, pPartialTicks);
      var center = new net.minecraft.world.phys.Vec3(0, pEntity.getBbHeight() * .52, 0);
      BossCombatVfx.projectileTrail(pPoseStack, pBuffer, pEntity, pPartialTicks, eye, center,
            SharedVfx.Profile.DESTRUCTION, pEntity.isDangerous() ? .34 : .22);
      BossCombatVfx.flash(pPoseStack, pBuffer, eye, center, SharedVfx.Profile.DESTRUCTION, .49, .18);
      super.render(pEntity, pEntityYaw, pPartialTicks, pPoseStack, pBuffer, pPackedLight);
   }

   protected float xOffset(float pTickCount) {
      return Mth.cos(pTickCount * 0.02F) * 5.0F;
   }

   public ResourceLocation getTextureLocation(WitherSkull pEntity) {
      return pEntity.isDangerous() ? WITHER_INVULNERABLE_LOCATION : WITHER_LOCATION;
   }
}
