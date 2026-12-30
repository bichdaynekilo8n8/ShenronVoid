package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.FractureField;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.world.fracture.FractureTimeline.CLAIM;


@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SkyfractureSceneRenderer {
    private static final ResourceLocation CANOPY = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "meshes/fracture/sky.json");
    private static float[][] canopy = new float[0][];
    private static ItemStack relicProjection;

    private SkyfractureSceneRenderer() { }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        boolean sky = CinematicRenderPipeline.sky(event);
        boolean lateSky = event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL
                && CinematicRenderPipeline.lateCosmicSky();
        if (!sky && !lateSky && !CinematicRenderPipeline.translucent(event)) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean obscured = event.getCamera().getFluidInCamera() != FogType.NONE
                || event.getCamera().getEntity() instanceof LivingEntity eye
                && (eye.hasEffect(MobEffects.DARKNESS) || eye.hasEffect(MobEffects.BLINDNESS));
        boolean reduced = CinematicMaterials.reduced() || mc.options.particles().get().getId() != 0;
        if (lateSky) {
            if (obscured || !CinematicRenderPipeline.resolvedSkyTarget()) return;
            float partial = CinematicRenderPipeline.context().partialTick();
            if (mc.level.effects() instanceof com.bich.shenron.client.event.UnknownRealmEffects realm)
                realm.renderResolvedSky(mc.level, partial, event.getModelViewMatrix(), event.getCamera());
            else CosmicSky.draw(event, mc.level, partial, reduced);
            return;
        }
        if (!sky) {
            RelicHand.prepare(event);
            RelicCinematics.draw(event,mc,reduced);
        }
        if (obscured) {
            if (!sky) renderEffects(event, mc, false, true, true);
            return;
        }
        if (sky && !CinematicRenderPipeline.lateCosmicSky()) CosmicSky.draw(event, mc.level, event.getPartialTick().getGameTimeDeltaPartialTick(false), reduced);
        renderEffects(event, mc, sky, reduced, false);
        var received = RelicPreview.scene(mc.level);
        if (received == null || !CovenantClientConfig.REALITY_EFFECTS.get()) return;
        var scene = received.packet().scene();
        var camera = event.getCamera().getPosition();
        double age = received.age(mc.level.getGameTime(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        double distance = Math.min(camera.distanceTo(scene.relic()), camera.distanceTo(scene.dragon()));
        if (age >= com.bich.shenron.world.fracture.FractureTimeline.END || distance > 256) return;
        var pose = event.getPoseStack();
        if (sky) {
            double weight = EndFractureCinematic.sky(age) * (1 - smooth(distance, 110, 242));
            if (weight <= .005) return;
            veil(event, weight * (reduced || CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .55 : .82), 0xdce2ff);
            return;
        }
        Vec3 gate = EndFractureCinematic.gate(scene);
        var bounds = new AABB(scene.dragon(), scene.relic()).minmax(new AABB(gate, gate)).inflate(65, 33, 65);
        if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)) return;
        boolean detail = !reduced && distance < 105;
        var ribbons = new RelicEnergyRender(event, detail ? 2 : 0, 0x534b594652000000L);
        EndFractureCinematic.draw(mc.level, scene, age, detail,
                !received.packet().created() && !received.packet().collected(), ribbons);
        pose.pushPose();
        try {
            var relative = scene.relic().subtract(camera);
            pose.translate(relative.x, relative.y, relative.z);
            if (!received.packet().created() && !received.packet().collected() && age >= 232 && age < CLAIM && distance < 96) {
                if (relicProjection == null) {
                    relicProjection = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
                    relicProjection.set(com.bich.shenron.world.fracture.RelicComponents.VEILED.get(), true);
                }
                var heart = EndFractureCinematic.heart(scene, age);
                pose.translate(heart.x, heart.y, heart.z);
                double dock = smooth(age,384,CLAIM);
                pose.mulPose(Axis.YP.rotation((float)(age*.011*(1-dock)+dock*1.24)));
                float scale = (float) smooth(age,232,320);
                pose.scale(scale, scale, scale);
                if (scale > .01F) {
                    SkyfractureRelicRenderer.assembly(age,() -> mc.getItemRenderer().renderStatic(relicProjection,
                            ItemDisplayContext.GROUND,LevelRenderer.getLightColor(mc.level,BlockPos.containing(scene.relic().add(0,1,0))),
                            OverlayTexture.NO_OVERLAY,pose,CinematicMaterials.SHEETS,mc.level,214));
                    CinematicMaterials.SHEETS.endBatch();
                }
            }
        } finally {
            pose.popPose();
        }
    }

    @SubscribeEvent
    public static void captions(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        VictoryClient.captions(event);
    }

    @SubscribeEvent
    public static void particles(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        VictoryClient.tick(mc);
        PhenomenonPresentation.tick(mc);
    }

    private static void renderEffects(RenderLevelStageEvent event, Minecraft mc, boolean sky, boolean reduced, boolean warningsOnly) {
        var camera = event.getCamera().getPosition();
        var buffs = mc.renderBuffers().bufferSource();
        var pose = event.getPoseStack();
        var level = mc.level;
        long now = level.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float fade = PhenomenonPresentation.fade(level, partial);
        boolean enabled = CovenantClientConfig.REALITY_EFFECTS.get();
        boolean drew = false;

        for (var active : FracturePacket.clientEffects(level)) {
            var effect = active.effect();
            var kind = effect.kind();
            if (RelicCinematics.handles(kind)) continue;
            boolean preview = effect.phenomenon() != null && effect.phenomenon().preview();
            if (kind.environmental() && (!enabled || !preview && fade <= 0 || UnknownGatewayPacket.suppresses(level, camera))) continue;
            double age = GuardianAwakeningVfx.age(level, active, partial);
            int duration = effect.duration();
            boolean cinematic = kind.environmental() && effect.phenomenon() != null;
            if (sky || kind == FracturePacket.Kind.RETURN || kind == FracturePacket.Kind.RESONANCE) continue;
            if (warningsOnly && !canHurt(kind)) continue;
            Vec3 origin = effect.origin();
            Vec3 target = effect.destination();
            if (target == null) target = origin;
            if (cinematic) {
                if (warningsOnly && camera.distanceToSqr(origin) > 45*45
                        && PhenomenonPresentation.distance(effect,camera) > 26) continue;
                double distance = PhenomenonPresentation.distance(effect,camera);
                double range = PhenomenonPresentation.range();
                if (distance > range) continue;
                double radius = switch (kind) {
                    case VOID_HEARTBEAT, REALITY_COLLAPSE, ABYSS_LIGHTNING, VOID_THUNDERSTORM -> 178;
                    case DRAGON_AFTERIMAGE, RETURN, SKY_PULSE, BLACK_SUN, BLACK_RAIN -> 116;
                    default -> 68;
                };
                if (distance > radius && !event.getFrustum().isVisible(new AABB(origin,origin).inflate(radius))) continue;
                double gain = (0.39 + .61 * effect.strength()) * (preview ? 1 : fade) * FractureField.envelope(age,duration)
                        * (1 - smooth(distance,range*.72,range));
                pose.pushPose();
                try {
                    pose.translate(-camera.x,-camera.y,-camera.z);
                    if (warningsOnly) CatastropheRenderer.draw(pose, level, effect, camera, age, gain, false);
                    else FractureAssets.weather(() -> CatastropheRenderer.draw(pose, level, effect, camera, age, gain,
                            !reduced && distance<76 && PhenomenonPresentation.budget()>=600));
                } finally { pose.popPose(); }
                continue;
            }
            if (kind.environmental()) continue;
            if (Math.min(camera.distanceToSqr(origin), camera.distanceToSqr(target)) > 130*130) continue;
            var bounds = new AABB(origin, target).inflate(13,26,13).expandTowards(0,30,0);
            if (!bounds.contains(camera) && !event.getFrustum().isVisible(bounds)) continue;
            boolean detail = !reduced && camera.distanceToSqr(target) < 76 * 76;
            var out = buffs.getBuffer(SILVER);
            pose.pushPose();
            try {
                var offset = origin.subtract(camera);
                pose.translate(offset.x, offset.y, offset.z);
                drew = true;
            } finally {
                pose.popPose();
            }
        }
        if (!sky && enabled && !warningsOnly && !UnknownGatewayPacket.suppresses(level,camera)) {
            pose.pushPose();
            try {
                pose.translate(-camera.x,-camera.y,-camera.z);
                FractureWeather.draw(pose,level,camera,partial);
            } finally { pose.popPose(); }
        }
        FractureAssets.flush();
        if (drew) buffs.endBatch(SILVER);
    }

    @SubscribeEvent
    public static void reloadSky(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            CosmicSky.reload(resources);
            RelicHand.clear();
            PhenomenonPresentation.stop(Minecraft.getInstance());
            RelicCinematics.reload();
        });
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            try (var reader = resources.getResourceOrThrow(CANOPY).openAsReader()) {
                canopy = new com.google.gson.Gson().fromJson(reader, float[][].class);
            } catch (java.io.IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        });
    }

    private static boolean canHurt(FracturePacket.Kind kind) {
        return switch (kind) {
            case TREMOR, CRACK, BLACK_RAIN, VOID_FOG, SHADOW_INVASION, SOUL_ESCAPE, INFERNAL_ERUPTION,
                    HELLFIRE_STORM, NETHER_CEILING_FRACTURE, LAVA_REVERSAL, VOID_THUNDERSTORM, VOID_HEARTBEAT,
                    ABYSS_LIGHTNING, VOID_SINGULARITY, ABYSSAL_WATCHER, REALITY_COLLAPSE -> true;
            default -> false;
        };
    }

    public static void veil(RenderLevelStageEvent event, double weight, int rgb) {
        var matrix = new org.joml.Matrix4f(event.getModelViewMatrix()).m30(0).m31(0).m32(0).scale(.05F);
        boolean realm = Minecraft.getInstance().level.dimension().equals(com.bich.shenron.world.UnknownRealm.KEY);
        double opacity = weight * CinematicMaterials.atmosphere();
        CinematicRenderPipeline.drawSky(realm, pass ->
                pass.draw(CinematicMaterials.NEBULA_MAP, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                        false, false, out -> {
                    for (float[] v : canopy)
                        pass.vertex(out, matrix, v[0], v[1], v[2], v[3], v[4], color(opacity * v[5], rgb), true);
                }));
    }

    public static float eclipseLight(float daylight) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !CovenantClientConfig.REALITY_EFFECTS.get()) return daylight;
        return Math.min(1, UnknownGatewayRenderer.daylight(daylight, mc) * (1 - .79F * PhenomenonPresentation.eclipse(mc.level))
                * PhenomenonPresentation.localSkyLight(mc.level)
                * RelicCinematics.ambientLight(mc.level,mc.gameRenderer.getMainCamera().getPosition()));
    }

    @SubscribeEvent
    public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || CinematicMaterials.reduced() || !CovenantClientConfig.REALITY_SHAKE.get()) return;
        double comfort = mc.options.screenEffectScale().get();
        if (comfort <= .001) return;
        var view = event.getCamera().getPosition();
        if (CovenantClientConfig.REALITY_EFFECTS.get() && CovenantClientConfig.REALITY_SHAKE.get()
                && !UnknownGatewayPacket.suppresses(level, view)) {
            float pitch = 0, roll = 0;
            float fade = PhenomenonPresentation.fade(level, event.getPartialTick());
            for (var active : FracturePacket.clientEffects(level)) {
                var effect = active.effect();
                double age = active.age(level.getGameTime(), event.getPartialTick());
                double stability = effect.phenomenon() != null && effect.phenomenon().preview() ? 1 : fade;
                double strength = PhenomenonPresentation.shake(effect, view, age) * stability * effect.strength() * comfort;
                if (effect.kind() == FracturePacket.Kind.TREMOR && !event.getCamera().getEntity().onGround())
                    strength *= .17;
                pitch += (float) (1.15 * strength * Math.sin(age * .95));
                roll += (float) (.88 * strength * Math.cos(age * .78));
            }
            event.setPitch(event.getPitch() + Math.clamp(pitch, -2.2F, 2.2F));
            event.setRoll(event.getRoll() + Math.clamp(roll, -1.8F, 1.8F));
        }
        for (var active : FracturePacket.clientEffects(level)) {
            double age = GuardianAwakeningVfx.age(level, active, event.getPartialTick());
            double amount = AwakenedGuardianRenderer.shake(active.effect(), age, view) * comfort;
            event.setPitch(event.getPitch() + (float) (amount * 1.62 * Math.sin(age * .74)));
            event.setRoll(event.getRoll() + (float) (amount * 1.18 * Math.cos(age * .94)));
        }
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor event) {
        var level = Minecraft.getInstance().level;
        if (level == null || !CovenantClientConfig.REALITY_EFFECTS.get()
                || !PhenomenonPresentation.clearView(event.getCamera())) return;
        float weight = (float) PhenomenonPresentation.weatherFog(level, event.getCamera().getPosition(), event.getPartialTick());
        float cold = VictoryClient.cooling();
        event.setRed(event.getRed() * (1 - cold*.23f));
        event.setGreen(event.getGreen() * (1 - cold*.12f));
        event.setBlue(event.getBlue() + cold*.028f);
        event.setRed(event.getRed() + (.17F - event.getRed()) * weight);
        event.setGreen(event.getGreen() + (.11F - event.getGreen()) * weight);
        event.setBlue(event.getBlue() + (.24F - event.getBlue()) * weight);
    }

    @SubscribeEvent
    public static void fogDistance(ViewportEvent.RenderFog event) {
        var level = Minecraft.getInstance().level;
        if (event.isCanceled() || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN || level == null
                || !CovenantClientConfig.REALITY_EFFECTS.get() || !PhenomenonPresentation.clearView(event.getCamera())) return;
        float weight = (float) PhenomenonPresentation.weatherFog(level, event.getCamera().getPosition(), event.getPartialTick());
        if (weight < .006F) return;
        float far = event.getFarPlaneDistance();
        float near = event.getNearPlaneDistance();
        event.setFarPlaneDistance(far * (1 - .79F * weight));
        event.setNearPlaneDistance(near * (1 - .94F * weight));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void unloaded(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel client) {
            FracturePacket.forgetClient(client);
            if (client != Minecraft.getInstance().level) return;
            RelicHand.clear();
            PhenomenonPresentation.stop(Minecraft.getInstance());
            RelicCinematics.clear();
            VictoryClient.reset(Minecraft.getInstance());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        RelicHand.clear();
        PhenomenonPresentation.stop(Minecraft.getInstance());
        RelicCinematics.clear();
        VictoryClient.reset(Minecraft.getInstance());
    }

    private static double smooth(double value, double from, double to) {
        double u = Math.clamp((value - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

}
