package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import com.mojang.math.Axis;
import com.mojang.blaze3d.systems.RenderSystem;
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
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.client.renderer.ShenronVfxGeometry.color;
import static com.bich.shenron.world.fracture.FractureTimeline.ASSEMBLY;
import static com.bich.shenron.world.fracture.FractureTimeline.CLAIM;


@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SkyfractureSceneRenderer {
    private static final ResourceLocation CANOPY = ResourceLocation.fromNamespaceAndPath(
            ShenronMod.MODID, "meshes/fracture/sky.json");
    private static final ResourceLocation ECLIPSE_VEIL = GuardianModels.id("textures/fracture/catastrophe/eclipse_veil.png");
    private static final ResourceLocation RELIC_NEBULA = GuardianModels.id("textures/sky/unknown_realm/nebula_2.png");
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
            drawDomainSky(event, partial);
            return;
        }
        if (!sky) {
            RelicHand.prepare(event);
            RelicCinematics.draw(event,mc,reduced);
        }
        if (obscured) {
            return;
        }
        if (sky && !CinematicRenderPipeline.lateCosmicSky()) {
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            CosmicSky.draw(event, mc.level, partial, reduced);
            drawDomainSky(event, partial);
        }
        if (!sky) PhenomenonPresentation.render(event);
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
            veil(event, weight * (reduced || CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .55 : .82), 0x8b52be);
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
            if (!received.packet().created() && !received.packet().collected() && age >= ASSEMBLY && age < CLAIM && distance < 96) {
                if (relicProjection == null) {
                    relicProjection = new ItemStack(ModItems.SKYFRACTURE_RELIC.get());
                    relicProjection.set(com.bich.shenron.world.fracture.RelicComponents.VEILED.get(), true);
                }
                var heart = EndFractureCinematic.heart(scene, age);
                pose.translate(heart.x, heart.y, heart.z);
                double dock = smooth(age,384,CLAIM);
                pose.mulPose(Axis.YP.rotation((float)(age*.011*(1-dock)+dock*1.24)));
                float scale = (float) smooth(age,ASSEMBLY,320);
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

    private static void drawDomainSky(RenderLevelStageEvent event, float partial) {
        var view = DomainClient.view(partial);
        if (view != null && DomainClient.visuals())
            CosmicSky.domain(event, view);
    }

    @SubscribeEvent
    public static void eclipseVeil(RenderGuiEvent.Pre event) {
        // Shader packs can light terrain independently of vanilla's light texture.
        if (!ShaderPackState.active() || !CinematicRenderPipeline.primaryCamera()) return;
        var mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        if (!PhenomenonPresentation.clearView(camera)) return;
        var eclipse = CosmicSky.eclipse(mc.level, camera.getPosition(), CinematicRenderPipeline.context().partialTick());
        if (eclipse == null || eclipse.darkness() < .015) return;
        var graphics = event.getGuiGraphics();
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            graphics.setColor(1, 1, 1, (float)(.53 * eclipse.darkness()));
            graphics.blit(ECLIPSE_VEIL, 0, 0, width, height, 0, 0, 64, 64, 64, 64);
            graphics.flush();
        } finally {
            graphics.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    @SubscribeEvent
    public static void captions(RenderGuiEvent.Post event) {
        VictoryClient.captions(event);
    }

    @SubscribeEvent
    public static void particles(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        VictoryClient.tick(mc);
    }

    @SubscribeEvent
    public static void reloadSky(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            RelicHand.clear();
            RelicCinematics.clear();
        });
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            try (var reader = resources.getResourceOrThrow(CANOPY).openAsReader()) {
                canopy = new com.google.gson.Gson().fromJson(reader, float[][].class);
            } catch (java.io.IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        });
    }

    public static void veil(RenderLevelStageEvent event, double weight, int rgb) {
        var matrix = new org.joml.Matrix4f(event.getModelViewMatrix()).m30(0).m31(0).m32(0).scale(.05F);
        boolean realm = Minecraft.getInstance().level.dimension().equals(com.bich.shenron.world.UnknownRealm.KEY);
        double opacity = weight * CinematicMaterials.atmosphere();
        CinematicRenderPipeline.drawSky(realm, pass ->
                pass.draw(RELIC_NEBULA, com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                        false, false, out -> {
                    for (float[] v : canopy)
                        pass.vertex(out, matrix, v[0], v[1], v[2], v[3], v[4], color(opacity * v[5], rgb), true);
                }));
    }

    public static float eclipseLight(float daylight) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || !CovenantClientConfig.REALITY_EFFECTS.get()) return daylight;
        return Math.min(1, daylight * (1 - .79F * PhenomenonPresentation.eclipse(mc.level))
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
            PhenomenonPresentation.stop();
            RelicCinematics.clear();
            VictoryClient.reset(Minecraft.getInstance());
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        RelicHand.clear();
        PhenomenonPresentation.stop();
        RelicCinematics.clear();
        VictoryClient.reset(Minecraft.getInstance());
    }

    private static double smooth(double value, double from, double to) {
        double u = Math.clamp((value - from) / (to - from), 0, 1);
        return u * u * (3 - 2 * u);
    }

}
