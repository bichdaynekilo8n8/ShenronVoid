package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.AltarSigilResonance;
import com.bich.shenron.world.altar.ShatteredVoidSigilItem;
import com.bich.shenron.world.altar.ShatteredVoidSigilItem.Appearance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import com.bich.shenron.client.renderer.SkillMeshes.*;
import static com.bich.shenron.client.renderer.AltarSigilRenderer.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;

public final class ShatteredVoidSigilRenderer extends GeoItemRenderer<ShatteredVoidSigilItem> {
    private static final ResourceLocation GEOMETRY = asset("geo/item/shattered_void_sigil.geo.json");
    private static final ResourceLocation ANIMATIONS = asset("animations/item/shattered_void_sigil.animation.json");
    private static final long ALTAR_ID = -2;
    private static final RenderType RESONANT_BODY = RenderType.entityTranslucent(texture(Appearance.RESONATING, false), false);
    private static final RenderType DORMANT_GLOW = glow(Appearance.DORMANT);
    private static final RenderType RESONANT_GLOW = glow(Appearance.RESONATING);
    private AltarSigilResonance.Motion held;
    private ItemDisplayContext heldContext;
    private PoseBlend heldPose;

    public ShatteredVoidSigilRenderer() {
        super(new SigilModel());
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override
            public void render(PoseStack pose, ShatteredVoidSigilItem item, BakedGeoModel baked, RenderType type,
                               MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
                if (vertices == null) return;
                if (heldPose == null) {
                    draw(pose, item, baked, buffers, DORMANT_GLOW, partial, overlay, 0xFFFFFFFF);
                    return;
                }
                double strength = heldPose.amount();
                double clock = held.time(partial);
                double pulse = AltarSigilResonance.pulse(clock);
                if (strength > .002) {
                    drawHeld(pose, baked, buffers.getBuffer(RESONANT_BODY), light, overlay, color(strength, 0xFFFFFF));
                }
                drawHeld(pose, baked, buffers.getBuffer(DORMANT_GLOW), LightTexture.FULL_BRIGHT, overlay,
                        color(1 - .47 * strength, mixRgb(strength, 0xFFFFFF, energyTint(strength))));
                if (strength > .002) {
                    drawHeld(pose, baked, buffers.getBuffer(RESONANT_GLOW), LightTexture.FULL_BRIGHT, overlay,
                            color(strength * (.76 + .24 * pulse), energyTint(strength)));
                }
            }
        });
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay) {
        var previous = held;
        var previousContext = heldContext;
        var previousPose = heldPose;
        held = AltarSigilResonance.held(stack, context);
        heldContext = context;
        heldPose = null;
        try {
            super.renderByItem(stack, context, pose, buffers, light, overlay);
        } finally {
            held = previous;
            heldContext = previousContext;
            heldPose = previousPose;
        }
    }

    @Override public ResourceLocation getTextureLocation(ShatteredVoidSigilItem item) {
        return texture(Appearance.DORMANT, false);
    }

    @Override
    public void actuallyRender(PoseStack pose, ShatteredVoidSigilItem item, BakedGeoModel baked, RenderType type,
                               MultiBufferSource buffers, VertexConsumer vertices, boolean reRender,
                               float partial, int light, int overlay, int tint) {
        var animations = held == null ? null : GeckoLibCache.getBakedAnimations().get(ANIMATIONS);
        if (animations == null || reRender) {
            super.actuallyRender(pose, item, baked, type, buffers, vertices, reRender, partial, light, overlay, tint);
            return;
        }
        if (vertices == null) return;
        double strength = held.strength(partial);
        var base = animations.getAnimation("animation.shattered_void_sigil.dormant");
        var accent = strength > 0 ? animations.getAnimation("animation.shattered_void_sigil.resonating") : null;
        // Advance both authored loops along the same phase. Changing strength changes the
        // elapsed-time rate, so neither loop restarts or jumps when the holder moves.
        double length = base == null ? 80 : Math.max(1, base.length());
        double cycle = (held.time(partial) % length) / length;
        heldPose = new PoseBlend(tracks(base), animationAge(base, cycle),
                tracks(accent), animationAge(accent, cycle), strength);
        held.capture(heldContext, pose.last().pose());
        drawHeld(pose, baked, vertices, light, overlay, tint);
    }

    private void drawHeld(PoseStack pose, BakedGeoModel baked, VertexConsumer out, int light, int overlay, int tint) {
        for (GeoBone root : baked.topLevelBones()) heldBone(pose, root, out, light, overlay, tint);
    }

    private void heldBone(PoseStack pose, GeoBone bone, VertexConsumer out, int light, int overlay, int tint) {
        pose.pushPose();
        heldPose.transform(pose, bone, true);
        renderCubesOfBone(pose, bone, out, light, overlay, tint);
        for (GeoBone child : bone.getChildBones()) heldBone(pose, child, out, light, overlay, tint);
        pose.popPose();
    }

    @Override
    public RenderType getRenderType(ShatteredVoidSigilItem item, ResourceLocation texture,
                                    MultiBufferSource buffers, float partial) {
        return RenderType.entityCutoutNoCull(texture);
    }

    void renderOnAltar(PoseStack pose, ShatteredVoidSigilItem item, MultiBufferSource.BufferSource buffers,
                       float partial, double opacity) {
        SigilModel model = (SigilModel) getGeoModel();
        BakedGeoModel baked = model.getBakedModel(GEOMETRY);
        var state = new AnimationState<>(item, 0, 0, partial, false);
        state.setData(DataTickets.TICK, item.getTick(null));
        model.handleAnimations(item, ALTAR_ID, state, partial);

        int tint = ShenronVfxGeometry.color(opacity, 0xFFFFFF);
        RenderType body = RenderType.entityTranslucent(texture(Appearance.ACTIVATED, false));
        draw(pose, item, baked, buffers, body, partial, OverlayTexture.NO_OVERLAY, tint);
        buffers.endBatch(body);
        RenderType glow = glow(Appearance.ACTIVATED);
        draw(pose, item, baked, buffers, glow, partial, OverlayTexture.NO_OVERLAY, tint);
        buffers.endBatch(glow);
    }

    private void draw(PoseStack pose, ShatteredVoidSigilItem item, BakedGeoModel baked, MultiBufferSource buffers,
                      RenderType type, float partial, int overlay, int tint) {
        VertexConsumer out = buffers.getBuffer(type);
        for (var bone : baked.topLevelBones())
            renderRecursively(pose, item, bone, type, buffers, out, true, partial,
                    LightTexture.FULL_BRIGHT, overlay, tint);
    }

    void renderSocket(PoseStack pose, MultiBufferSource buffers,
                      double crack, double shatter, double time) {
        var baked = getGeoModel().getBakedModel(GEOMETRY);
        var body = RenderType.entityTranslucent(texture(Appearance.ACTIVATED, false), false);
        var emissive = glow(Appearance.ACTIVATED);
        for (RenderType pass : new RenderType[]{body, emissive}) {
            var vertices = buffers.getBuffer(pass);
            for (GeoBone root : baked.topLevelBones())
                socketBones(pose, root, vertices, shatter);
            if (buffers instanceof MultiBufferSource.BufferSource immediate) immediate.endBatch(pass);
        }
        if (crack > 0 && shatter == 0)
            SkillMeshes.model(Asset.SILVER_SHARDS, new Key(this, 0, 1), SkillMeshes.socket(pose, 0, 0, 0),
                    SkillMeshes.FORWARD, .47, .64, .22, crack * (.75 + .21 * Math.sin(time * .5)), time, Priority.BODY);
    }

    private void socketBones(PoseStack pose, GeoBone bone, VertexConsumer vertices, double shatter) {
        pose.pushPose();
        try {
            // The authored Sigil bones have neutral rotations. Cube pivots and UVs still
            // come from the original GeckoLib model, independent of the held-item pose.
            int index = switch (bone.getName()) {
                case "fragment_1" -> 1;
                case "fragment_2" -> 2;
                case "fragment_3" -> 3;
                case "fragment_4" -> 4;
                case "fragment_5" -> 5;
                case "fragment_6" -> 6;
                case "core" -> 7;
                case "stone" -> 8;
                case "frame" -> 9;
                case "vortex" -> 10;
                default -> 0;
            };
            double alpha = 1;
            if (index != 0 && shatter > 0) {
                double angle = index * 2.399963;
                double outward = Math.sin(Math.PI * Math.pow(shatter, .68));
                double distance = outward * (index <= 6 ? 2.45 : 1.25);
                pose.translate(distance * Math.cos(angle), outward * (.56 + index % 3 * .35) - shatter * shatter * 1.65,
                        distance * Math.sin(angle));
                pose.mulPose(Axis.YP.rotationDegrees((float) (shatter * (95 + 44 * index))));
                pose.mulPose(Axis.ZP.rotationDegrees((float) (outward * (index % 2 == 0 ? 85 : -85))));
                float size = (float) Math.max(.04, 1 - shatter * shatter);
                pose.scale(size, size, size);
                alpha = 1 - Math.max(0, (shatter - .57) / .43);
            }
            renderCubesOfBone(pose, bone, vertices, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    ShenronVfxGeometry.color(alpha, 0xFFFFFF));
            for (GeoBone child : bone.getChildBones()) socketBones(pose, child, vertices, shatter);
        } finally {
            pose.popPose();
        }
    }

    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }

    private static ResourceLocation texture(Appearance appearance, boolean glow) {
        return asset("textures/item/shattered_void_sigil_" + appearance.variant() + (glow ? "_glowing" : "") + ".png");
    }

    private static RenderType glow(Appearance appearance) {
        return RenderType.entityTranslucentEmissive(texture(appearance, true));
    }

    private static final class SigilModel extends GeoModel<ShatteredVoidSigilItem> {
        @Override @Deprecated public ResourceLocation getModelResource(ShatteredVoidSigilItem item) { return GEOMETRY; }
        @Override public ResourceLocation getAnimationResource(ShatteredVoidSigilItem item) { return ANIMATIONS; }
        @Override @Deprecated public ResourceLocation getTextureResource(ShatteredVoidSigilItem item) { return texture(Appearance.DORMANT, false); }

        @Override
        public void handleAnimations(ShatteredVoidSigilItem item, long id, AnimationState<ShatteredVoidSigilItem> state,
                                     float partial) {
            state.setData(ShatteredVoidSigilItem.APPEARANCE, id == ALTAR_ID ? Appearance.ACTIVATED : Appearance.DORMANT);
            super.handleAnimations(item, id, state, partial);
        }
    }
}
