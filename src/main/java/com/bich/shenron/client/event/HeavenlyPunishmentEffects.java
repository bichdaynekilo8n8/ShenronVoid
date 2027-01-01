package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.HeavenlyPunishmentRenderer;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import com.bich.shenron.combat.DivineSuppression;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

import static com.bich.shenron.combat.PunishmentTimeline.fade;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class HeavenlyPunishmentEffects {
    private static final ResourceLocation FRACTURES = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,
            "textures/vfx/punishment/suppression.png");

    private HeavenlyPunishmentEffects() {}

    @SubscribeEvent public static void input(MovementInputUpdateEvent event) {
        if (!DivineSuppression.hard(event.getEntity())) return;
        var input = event.getInput();
        input.forwardImpulse = input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = false;
        event.getEntity().setSprinting(false);
    }

    @SubscribeEvent public static void action(InputEvent.InteractionKeyMappingTriggered event) {
        if (DivineSuppression.hard(Minecraft.getInstance().player)) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent public static void tint(ViewportEvent.ComputeFogColor event) {
        if (!CinematicRenderPipeline.primaryCamera()) return;
        float intensity = (float)HeavenlyPunishmentRenderer.exposure(event.getCamera().getPosition(), (float)event.getPartialTick());
        if (intensity <= .001f) return;
        event.setRed(event.getRed() * (1 - .66f * intensity) + .046f * intensity);
        event.setGreen(event.getGreen() * (1 - .75f * intensity) + .021f * intensity);
        event.setBlue(event.getBlue() * (1 - .55f * intensity) + .071f * intensity);
    }

    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (!ShenronVisualBudget.allowShake() || !CinematicRenderPipeline.primaryCamera()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || CovenantClientConfig.REDUCED.get()) return;
        float partial = (float)event.getPartialTick();
        double age = DivineSuppression.age(mc.player);
        double impulse = HeavenlyPunishmentRenderer.finalImpulse(event.getCamera().getPosition(), partial);
        double scale = mc.options.screenEffectScale().get();
        if (age >= 0) {
            age += partial;
            double hit = 1 - fade(age, 0, 3);
            double sink = fade(age, 0, 4) * (1 - fade(age, 12, 26));
            event.setPitch(event.getPitch() + (float)((4.2 * hit + 2.1 * sink + .39 * Math.sin(age * 1.17) * sink) * scale));
            event.setRoll(event.getRoll() + (float)(Math.sin(age * .81) * sink * .61 * scale));
        }
        double clock = (mc.level.getGameTime() % 512) + partial;
        event.setPitch(event.getPitch() + (float)(impulse * Math.sin(clock * 1.47) * 1.7 * scale));
        event.setRoll(event.getRoll() + (float)(impulse * Math.sin(clock * 1.09) * .92 * scale));
    }

    public static float suppression(float partial) {
        var mc = Minecraft.getInstance();
        int age = DivineSuppression.age(mc.player);
        if (age < 0 || mc.screen != null) return 0;
        return (float)((1 - fade(age + partial, 10, 30)) * mc.options.screenEffectScale().get());
    }

    public static float impulse(float partial) {
        var mc = Minecraft.getInstance();
        int age = DivineSuppression.age(mc.player);
        if (age < 0 || mc.screen != null || CovenantClientConfig.REDUCED.get()
                || CovenantClientConfig.REALITY_REDUCED_FLASH.get()) return 0;
        return (float)((1 - fade(age + partial, 0, 3)) * mc.options.screenEffectScale().get());
    }

    @SubscribeEvent public static void screen(RenderGuiEvent.Pre event) {
        var mc = Minecraft.getInstance();
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double strength = suppression(partial);
        var camera = mc.gameRenderer.getMainCamera();
        if (camera.isInitialized() && mc.screen == null) {
            double exposure = HeavenlyPunishmentRenderer.exposure(camera.getPosition(), partial);
            strength = Math.max(strength, .43 * HeavenlyPunishmentRenderer.finalImpulse(camera.getPosition(), partial));
            strength = Math.max(strength, .16 * exposure * mc.options.screenEffectScale().get());
        }
        if (strength <= .005) return;
        var gui = event.getGuiGraphics();
        gui.flush();
        RenderSystem.enableBlend();
        var color = RenderSystem.getShaderColor().clone();
        gui.setColor(1, 1, 1, (float)(strength * (CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? .57 : .88)));
        try {
            int age = DivineSuppression.age(mc.player);
            int frame = age < 24 ? 0 : Math.min(3, 1 + (age - 24) / 2);
            gui.blit(FRACTURES, 0, 0, gui.guiWidth(), gui.guiHeight(), frame * 320, 0, 320, 180, 1280, 180);
        } finally {
            gui.setColor(color[0], color[1], color[2], color[3]);
            RenderSystem.disableBlend();
        }
    }

    public static void pose(HumanoidModel<?> model, LivingEntity entity, float partialAge) {
        var mc = Minecraft.getInstance();
        int ticks = DivineSuppression.age(entity);
        if (ticks < 0 || entity == mc.player && mc.options.getCameraType().isFirstPerson()) return;
        double age = ticks + Math.clamp(partialAge - entity.tickCount, 0, 1);
        float impact = (float)((1 - fade(age, 1, 5)) * fade(age, -.8, 1.6));
        float crouch = (float)(fade(age, 0, 4) * (1 - fade(age, 11, 25)));
        model.body.xRot += .37f * crouch + .20f * impact;
        model.body.y += 2.3f * crouch;
        model.head.xRot += .42f * crouch + .30f * impact;
        model.head.zRot += .065f * crouch;
        model.head.y += 2.6f * crouch;
        model.rightArm.xRot = model.rightArm.xRot * (1 - crouch) + (.28f + .31f * impact) * crouch;
        model.leftArm.xRot = model.leftArm.xRot * (1 - crouch) + (.14f + .40f * impact) * crouch;
        model.rightArm.zRot += .15f * crouch;
        model.leftArm.zRot -= .23f * crouch;
        model.rightArm.y += 2.4f * crouch;
        model.leftArm.y += 2.4f * crouch;
        model.rightLeg.xRot -= .48f * crouch;
        model.leftLeg.xRot -= .36f * crouch;
        model.rightLeg.y += 1.9f * crouch;
        model.leftLeg.y += 1.9f * crouch;
        model.hat.copyFrom(model.head);
    }
}
