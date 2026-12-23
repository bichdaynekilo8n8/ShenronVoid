package com.bich.shenron.client.event;

import com.bich.shenron.client.renderer.PhotonSkillVfx;
import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Counter-rotating 3D lattice with the actual 36x36 boundary; no world/shader mutation. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class RealityInversionVisuals {
    private RealityInversionVisuals(){ }
    @SubscribeEvent public static void world(RenderLevelStageEvent event) {
        if (!PhotonSkillVfx.frame(event)) return;
        var game = Minecraft.getInstance();
        if (game.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = game.level.getGameTime() + partial;
        for (var field : RealityInversion.fields(game.level)) {
            if (now < field.start() || now >= field.end()) continue;
            double age = now - field.start();
            float fade = ShenronVisualBudget.envelope(age, field.end() - field.start(), 8, 8);
            var owner = game.level.getEntity(field.entityId());
            Vec3 center = owner == null ? field.center() : owner.getPosition(partial);
            Vec3 lens = game.player != null && RealityInversion.affected(game.player)
                    ? event.getCamera().getPosition().add(game.player.getLookAngle().scale(9)) : center;
            com.bich.shenron.client.renderer.FractureLens.skill(lens, 13, .54 * fade, -age, false);
            PhotonSkillVfx.ground(PhotonSkillVfx.Asset.INVERSION_RIP, field.owner(), center.add(0, -17.96, 0),
                    18, 18, fade * .68, -age, PhotonSkillVfx.Priority.CUE);
            PhotonSkillVfx.model(PhotonSkillVfx.Asset.INVERSION_VEIL, field.owner(), center,
                    Vec3.directionFromRotation((float) (age * 2.1), (float) (-age * 5)),
                    8, 8, 8, fade * .36, -age, PhotonSkillVfx.Priority.BODY);
        }
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||!RealityInversion.affected(mc.player))return;
        var gui=e.getGuiGraphics();
        gui.fill(0,0,gui.guiWidth(),gui.guiHeight(),0x0C6736A3);
        gui.drawCenteredString(mc.font,Component.translatable("reality_inversion.shenronvoid.active"),gui.guiWidth()/2,gui.guiHeight()-72,0xFFE5CEFF);
    }
}
