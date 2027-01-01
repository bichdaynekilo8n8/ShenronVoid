package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.ReincarnatedSounds;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.IdentityHashMap;
import java.util.Map;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ReincarnatedEffects {
    private static final Map<EntityType<?>, String> SKINS = Map.ofEntries(
            Map.entry(EntityType.ZOMBIE, "zombie"), Map.entry(EntityType.ZOMBIE_VILLAGER, "zombie_villager"),
            Map.entry(EntityType.HUSK, "husk"), Map.entry(EntityType.DROWNED, "drowned"),
            Map.entry(EntityType.SKELETON, "skeleton"), Map.entry(EntityType.STRAY, "stray"),
            Map.entry(EntityType.WITHER_SKELETON, "wither_skeleton"), Map.entry(EntityType.PHANTOM, "phantom"),
            Map.entry(EntityType.ZOMBIFIED_PIGLIN, "zombified_piglin"), Map.entry(EntityType.ZOGLIN, "zoglin"),
            Map.entry(EntityType.ZOMBIE_HORSE, "horse_zombie"), Map.entry(EntityType.SKELETON_HORSE, "horse_skeleton"));
    private static final net.minecraft.resources.ResourceLocation POSSESSION = GuardianModels.texture("wither", "possession.png");
    private static WitherBoss nearby;
    private static float night;
    private static final Map<WitherBoss, Voices> SOURCES = new IdentityHashMap<>();

    static void addLayers(EntityRenderersEvent.AddLayers event) {
        SKINS.forEach((type, file) -> {
            EntityRenderer<?> renderer = event.getRenderer(type);
            if (renderer instanceof LivingEntityRenderer<?, ?> livingRenderer) {
                addSkinLayer(livingRenderer, GuardianModels.texture("wither", file + "_possessed.png"));
            }
        });
    }

    private static <T extends LivingEntity, M extends EntityModel<T>> void addSkinLayer(
            LivingEntityRenderer<T, M> renderer, ResourceLocation texture) {
        renderer.addLayer(new RenderLayer<T, M>(renderer) {
            @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, T mob,
                    float swing, float amount, float partial, float age, float yaw, float pitch) {
                if (!GuardianAppearance.servantSkin(mob) || mob.isInvisible() || ShaderPackState.shadowPass()) return;
                getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.eyes(texture)),
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
                double since = mob.level().getGameTime() - GuardianAppearance.beat(mob) + (double)partial;
                if (since >= 0 && since < 10 && CovenantClientConfig.REALITY_EFFECTS.get()
                        && !CovenantClientConfig.REALITY_REDUCED_FLASH.get()) {
                    getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(POSSESSION, false)),
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                            ShenronVfxGeometry.color(.85 * (1 - since / 10), 0xe5caff));
                }
            }
        });
    }

    private static final class Voice extends AbstractTickableSoundInstance {
        private final WitherBoss boss;
        private final boolean laser, weakened;
        private float targetPitch = 1;

        Voice(WitherBoss boss, boolean laser, boolean weakened) {
            super(ReincarnatedSounds.boss(laser ? "laser" : weakened ? "loop_weakened" : "loop"),
                    SoundSource.HOSTILE, SoundInstance.createUnseededRandom());
            this.boss = boss;
            this.laser = laser;
            this.weakened = weakened;
            looping = !laser;
            attenuation = laser ? Attenuation.NONE : Attenuation.LINEAR;
            volume = laser ? 1 : 10;
            tick();
        }

        @Override public void tick() {
            if (boss.isRemoved() || boss.level() != Minecraft.getInstance().level || boss.isSilent()
                    || GuardianAppearance.started(boss) < 0) { stop(); return; }
            long now = boss.level().getGameTime();
            Vec3 at = boss.position();
            if (laser) {
                var cast = GuardianAppearance.combat(boss);
                if (boss.isDeadOrDying() || cast.attack() != GuardianAttack.LASER) { stop(); return; }
                if (cast.witherCast().firing(now - cast.tick())) at = cast.to();
            } else if (weakened) {
                long end = GuardianAppearance.awakeningEnd(boss);
                pitch = now < end ? .1f + 1.9f * Mth.clamp((float) (now - GuardianAppearance.started(boss))
                        / (end - GuardianAppearance.started(boss)), 0, 1)
                        : Math.max(1, 1.5f - 2.25f * boss.getHealth() / boss.getMaxHealth());
            } else {
                if (random.nextInt(100) == 0) targetPitch = 1 + (float) random.nextGaussian() * .25f;
                pitch = Mth.lerp(.05f, pitch, targetPitch);
            }
            x = at.x; y = at.y; z = at.z;
            float gain = CovenantClientConfig.REALITY_VOLUME.get().floatValue();
            volume = gain * (laser ? 1 : 10 * Mth.clamp((200 - boss.deathTime) / 110f, 0, 1));
        }
    }

    private static final class Voices {
        private Voice hum, laser;
        private long lastLaser = Long.MIN_VALUE;
        private long retry;

        void tick(Minecraft mc, WitherBoss boss, long now) {
            var sounds = mc.getSoundManager();
            if (boss.isSilent() || mc.options.getSoundSourceVolume(SoundSource.HOSTILE) <= 0
                    || CovenantClientConfig.REALITY_VOLUME.get() <= 0) { clear(); return; }
            boolean weak = now < GuardianAppearance.awakeningEnd(boss) || boss.isPowered();
            if (hum == null || hum.weakened != weak || now >= retry && !sounds.isActive(hum)) {
                if (hum != null) sounds.stop(hum);
                hum = new Voice(boss, false, weak);
                sounds.play(hum);
                retry = now + 20;
            }
            var cast = GuardianAppearance.combat(boss);
            boolean firing = !boss.isDeadOrDying() && cast.attack() == GuardianAttack.LASER
                    && now >= cast.tick() && now - cast.tick() < cast.witherCast().duration();
            if (laser != null && (!firing || lastLaser != cast.tick())) {
                sounds.stop(laser);
                laser = null;
            }
            if (firing && lastLaser != cast.tick()) {
                lastLaser = cast.tick();
                laser = new Voice(boss, true, false);
                sounds.play(laser);
            }
        }

        void clear() {
            var sounds = Minecraft.getInstance().getSoundManager();
            if (laser != null) sounds.stop(laser);
            if (hum != null) sounds.stop(hum);
            hum = laser = null;
        }
    }

    @SubscribeEvent public static void joined(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof WitherBoss boss)
            SOURCES.computeIfAbsent(boss, ignored -> new Voices());
    }

    @SubscribeEvent public static void left(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof WitherBoss boss) {
            var voices = SOURCES.remove(boss);
            if (voices != null) voices.clear();
            if (boss == nearby) nearby = null;
        }
    }

    @SubscribeEvent public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        SOURCES.entrySet().removeIf(entry -> {
            if (entry.getKey().level() != event.getLevel()) return false;
            entry.getValue().clear();
            return true;
        });
        if (nearby != null && nearby.level() == event.getLevel()) { nearby = null; night = 0; }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        nearby = null;
        night = 0;
        SOURCES.values().forEach(Voices::clear);
        SOURCES.clear();
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || mc.player == null) return;
        double best = Double.MAX_VALUE;
        nearby = null;
        if (!SOURCES.isEmpty()) for (var entry : SOURCES.entrySet()) {
            var boss = entry.getKey();
            if (boss.level() != mc.level || boss.isRemoved() || GuardianAppearance.started(boss) < 0
                    || boss.distanceToSqr(mc.player) > 128 * 128) {
                entry.getValue().clear();
                continue;
            }
            entry.getValue().tick(mc, boss, mc.level.getGameTime());
            double d = boss.distanceToSqr(mc.player);
            if (d < best) { best = d; nearby = boss; }
        }
        if (nearby == null) { night = Mth.approach(night, 0, .04F); return; }
        boolean opening = mc.level.getGameTime() < GuardianAppearance.awakeningEnd(nearby);
        night = Mth.approach(night, opening || nearby.deathTime >= 90 || !CovenantClientConfig.REALITY_EFFECTS.get()
                ? 0 : Mth.clamp((128 - nearby.distanceTo(mc.player)) / 64, 0, 1), .015F);
    }

    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor event) {
        if (night <= 0) return;
        event.setRed(event.getRed() * (1 - night * .41F));
        event.setGreen(event.getGreen() * (1 - night * .78F));
        event.setBlue(event.getBlue() * (1 - night * .67F));
    }

    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        if (nearby == null || !CovenantClientConfig.REALITY_SHAKE.get() || CovenantClientConfig.REALITY_REDUCED_FLASH.get()) return;
        var state = GuardianAppearance.combat(nearby);
        double age = nearby.level().getGameTime() + event.getPartialTick() - state.tick();
        double t = nearby.deathTime > 0 ? nearby.deathTime - 90 + event.getPartialTick()
                : state.attack() == GuardianAttack.LASER ? age - state.witherCast().windup()
                : state.attack() == GuardianAttack.BARRAGE ? age - state.witherCast().rise() : -1;
        var blast = GuardianAppearance.witherPulse(nearby, true);
        if (blast != null) {
            double dt = nearby.level().getGameTime() - blast.tick() + event.getPartialTick();
            if (dt >= 0 && dt < 20) {
                double d = event.getCamera().getPosition().distanceTo(blast.at());
                double force = .25 * Math.max(0, 1 - d / 10) + .05 * Math.max(0, 1 - d / 100);
                event.setPitch(event.getPitch() + (float)(force * (1 - dt / 20) * Math.sin(dt * 2)));
            }
        }
        if (t < 0 || t > 40) return;
        double distance = event.getCamera().getPosition().distanceTo(nearby.position());
        float amplitude = (float)(.52 * (1 - t / 40) * Math.max(0, 1 - distance / 50));
        event.setPitch(event.getPitch() + amplitude * (float)Math.sin(t * 2.1));
        event.setRoll(event.getRoll() + amplitude * (float)Math.cos(t * 1.7));
    }
}
