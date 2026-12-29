package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.model.GuardianRig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.IOException;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class GuardianModels {
    private static EntityRendererProvider.Context context;
    private static GuardianWardenRenderer warden;
    private static com.bich.shenron.reborn.client.render.DragonRenderer reborn;
    private static GuardianWitherRenderer wither;
    private static BetterWitherSkullRenderer skull;
    private static GuardianRig.Loaded<WitherBoss> witherRig;
    private static boolean wardenTexture, wardenGlow;
    private static final org.joml.Quaternionf SOCKET_ROTATION = new org.joml.Quaternionf();

    private GuardianModels() { }

    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        context = event.getContext();
        reborn = new com.bich.shenron.reborn.client.render.DragonRenderer(context);
        warden = new GuardianWardenRenderer(context);
        wither = null;
        skull = new BetterWitherSkullRenderer(context);
        ReincarnatedEffects.addLayers(event);
    }

    public static void registerReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new GuardianMorphMaterials());
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            GuardianAssets.reload(resources);
            GuardianAwakeningVfx.clear();
            wardenTexture = resources.getResource(id("textures/entity/abyssal_warden.png")).isPresent();
            wardenGlow = resources.getResource(id("textures/entity/abyssal_warden_glowmask.png")).isPresent();
            if (!wardenTexture || !wardenGlow) ShenronMod.LOGGER.warn("Missing Abyssal Warden texture or glow mask on resource reload");
            witherRig = load(resources, "wither", "wither.png", "wither_glow.png", "wither_armour.png");
            if (witherRig != null && witherRig.armor() == null) {
                ShenronMod.LOGGER.error("Guardian Wither rig lacks its armor layer");
                witherRig = null;
            }
            com.bich.shenron.client.renderer.wither.WitherBossHud.install(
                    witherRig == null ? null : load(resources, "wither", "wither_invulnerable.png", "wither_flash.png",
                            "wither_exploding.png", "wither_laser.png"), resources);
            wither = null;
        });
    }

    private static <T extends LivingEntity> GuardianRig.Loaded<T> load(
            ResourceManager resources, String boss, String... textures) {
        var resource = resources.getResource(id("guardians/" + boss + ".json"));
        if (resource.isEmpty()) {
            if (boss.equals("wither")) ShenronMod.LOGGER.error("Missing shenronvoid:guardians/wither.json on reload");
            return null;
        }
        for (String name : textures) {
            if (resources.getResource(texture(boss, name)).isEmpty()) {
                ShenronMod.LOGGER.warn("Missing local guardian texture {}/{}", boss, name);
                return null;
            }
        }
        try (var reader = resource.get().openAsReader()) {
            return GuardianRig.load(JsonParser.parseReader(reader).getAsJsonObject());
        } catch (IOException | RuntimeException ex) {
            ShenronMod.LOGGER.warn("Could not load local guardian model {}", boss, ex);
            return null;
        }
    }

    public static boolean showDragon(EnderDragon dragon) {
        return com.bich.shenron.reborn.BetterEnderDragon.visible(dragon)
                || dragon.level().dimension() == net.minecraft.world.level.Level.END
                && GuardianAppearance.started(dragon) >= 0
                && com.bich.shenron.reborn.monster.MonsterKind.ENDER_DRAGON.spawnAnimation();
    }

    public static EntityRenderer<?> replacement(Entity entity) {
        if (entity instanceof EnderDragon dragon && showDragon(dragon)
                && com.bich.shenron.reborn.client.render.DragonRenderer.ready())
            return reborn;
        if (entity instanceof net.minecraft.world.entity.projectile.WitherSkull && GuardianAppearance.marked(entity)) return skull;
        if (!(entity instanceof LivingEntity boss) || boss.getType() != EntityType.WARDEN && boss.getType() != EntityType.WITHER
                || GuardianAppearance.started(boss) < 0
                || age(boss, 0) < profile(boss).materialized()) return null;
        return awakenedRenderer(entity);
    }

    private static EntityRenderer<?> awakenedRenderer(Entity entity) {
        if (entity.getType() == EntityType.WARDEN && entity instanceof Warden mob &&
                GuardianAppearance.started(mob) >= 0 && warden != null && warden.available())
            return warden;
        if (entity.getType() == EntityType.WITHER && entity instanceof WitherBoss mob &&
                GuardianAppearance.started(mob) >= 0 && witherRig != null && context != null) {
            if (wither == null) wither = new GuardianWitherRenderer(context, witherRig);
            return wither;
        }
        return null;
    }

    public static void form(LivingEntity boss, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (boss.getType() != EntityType.WARDEN && boss.getType() != EntityType.WITHER
                || GuardianAppearance.started(boss) < 0 || boss.isInvisible() || boss.isDeadOrDying()) return;
        var profile = profile(boss);
        double age = age(boss, partial);
        if (age <= profile.firstForm() || age >= profile.materialized() || !dissolving(boss, partial)) return;
        if (boss instanceof Warden w && awakenedRenderer(w) instanceof GuardianWardenRenderer renderer)
            renderer.form(w, yaw, partial, pose, buffers, light);
        else if (boss instanceof WitherBoss w && awakenedRenderer(w) instanceof GuardianWitherRenderer renderer)
            renderer.form(w, yaw, partial, pose, buffers, light);
    }

    public static GuardianAwakening profile(LivingEntity boss) {
        return boss instanceof Warden ? GuardianAwakening.SCULK : boss instanceof WitherBoss ? GuardianAwakening.SOUL : GuardianAwakening.VOID;
    }

    public static double age(LivingEntity boss, float partial) {
        long start = GuardianAppearance.started(boss);
        return start < 0 ? -1 : boss.level().getGameTime() - start + (double)partial;
    }

    public static boolean tracksMorph(LivingEntity boss, float partial) {
        double age = age(boss, partial);
        return age >= 0 && !boss.isDeadOrDying() && !boss.isInvisible() && !ShaderPackState.shadowPass()
                && (age < GuardianAwakening.DURATION || com.bich.shenron.world.altar.CovenantClientConfig.GUARDIAN_AURA.get() > 0)
                && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(boss.position()) < 96 * 96;
    }

    public static void morphPoint(LivingEntity boss, float partial, boolean incoming, int slot,
                                  PoseStack pose, float x, float y, float z) {
        GuardianAwakeningVfx.capture(boss, incoming, slot, pose, x, y, z, partial);
    }

    public static void socket(LivingEntity boss, float partial, int slot, PoseStack pose, GeoBone bone, float x, float y, float z) {
        pose.pushPose();
        try {
            RenderUtil.translateMatrixToBone(pose, bone);
            RenderUtil.translateToPivotPoint(pose, bone);
            pose.mulPose(SOCKET_ROTATION.rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX()));
            pose.scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
            morphPoint(boss, partial, true, slot, pose, x, y, z);
        } finally {
            pose.popPose();
        }
    }

    public static void morphPart(LivingEntity boss, float partial, int slot, PoseStack pose,
                                  float x, float y, float z, ModelPart... chain) {
        pose.pushPose();
        try {
            for (var part : chain) part.translateAndRotate(pose);
            morphPoint(boss, partial, false, slot, pose, x, y, z);
        } finally {
            pose.popPose();
        }
    }

    public static float brace(GuardianAwakening timeline, double age) {
        return (float)(FractureTimeline.smooth(age, timeline.infusion + 4, timeline.compression + 7)
                * (1 - FractureTimeline.smooth(age, timeline.burst + 2, timeline.reveal() + 14)));
    }

    public static void braceWitherHead(ModelPart head, int side, double age, float weight) {
        float bend = (float)FractureTimeline.smooth(age, 16 + side * 4, 49) * weight;
        head.xRot += .45F * bend;
        head.zRot += side * .18F * bend;
        head.y += 1.5F * bend;
    }

    public static void poseVanillaWarden(WardenModel<?> model, double age, Runnable draw) {
        var timeline = GuardianAwakening.SCULK;
        float spread = brace(timeline, age);
        var chest = model.root().getChild("bone").getChild("body");
        var left = chest.getChild("left_arm");
        var right = chest.getChild("right_arm");
        var c = chest.storePose();
        var l = left.storePose();
        var r = right.storePose();
        try {
            chest.xRot += .39F * spread + (float)Math.sin(age * .48) * .047F * spread;
            chest.y += 1.9F * spread;
            left.xRot -= .27F * spread;
            right.xRot -= .21F * spread;
            left.zRot -= .26F * spread;
            right.zRot += .26F * spread;
            draw.run();
        } finally {
            chest.loadPose(c);
            left.loadPose(l);
            right.loadPose(r);
        }
    }

    public static boolean dissolving(LivingEntity boss, float partial) {
        if (boss.isInvisible() || boss.isDeadOrDying()) return false;
        double age = age(boss, partial);
        var profile = profile(boss);
        var stage = profile.stage(age);
        if (age >= profile.materialized() || stage.ordinal() < GuardianAwakening.Stage.ENERGY_INFUSION.ordinal()
                || stage.ordinal() > GuardianAwakening.Stage.EXPLOSION.ordinal()) return false;
        return switch (profile) {
            case SCULK -> boss.getType() == EntityType.WARDEN && warden != null && warden.available()
                    && GuardianMorphMaterials.available(GuardianMorphMaterials.OLD_WARDEN, GuardianMorphMaterials.NEW_WARDEN);
            case SOUL -> boss.getType() == EntityType.WITHER && witherRig != null && context != null
                    && GuardianMorphMaterials.available(GuardianMorphMaterials.OLD_WITHER, GuardianMorphMaterials.NEW_WITHER);
            case VOID -> false;
        };
    }

    static boolean wardenTextureAvailable() { return wardenTexture; }
    static boolean wardenGlowAvailable() { return wardenGlow; }

    @SubscribeEvent
    public static void atmosphere(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        GuardianAwakeningVfx.tick(mc);
    }

    public static boolean inFrustum(Entity entity, Frustum frustum, double x, double y, double z, double radius) {
        return entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBoxForCulling().inflate(radius));
    }

    static ResourceLocation texture(String boss, String file) {
        return id("textures/entity/guardians/" + boss + "/" + file);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path);
    }

    static final class Transition {
        private String current, previous;
        private double changed, started, previousStart;

        void select(String clip, double now, double origin) {
            if (clip.equals(current)) return;
            previous = current;
            previousStart = started;
            current = clip;
            changed = now;
            started = origin;
        }

        void sample(double now, ClipSampler sampler) {
            float weight = previous == null ? 1 : Mth.clamp((float)((now - changed) / 6), 0, 1);
            weight = weight * weight * (3 - 2 * weight);
            if (weight < 1) sampler.apply(previous, (float)(now - previousStart), 1 - weight);
            sampler.apply(current, (float)(now - started), weight);
        }
    }

    interface ClipSampler {
        void apply(String clip, float time, float weight);
    }
}
