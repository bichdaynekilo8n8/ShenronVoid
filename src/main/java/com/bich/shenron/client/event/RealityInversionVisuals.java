package com.bich.shenron.client.event;

import com.bich.shenron.combat.RealityInversion;
import com.bich.shenron.client.renderer.ShenronVisualBudget;
import net.minecraft.client.Minecraft;
import com.bich.shenron.client.renderer.SkillMeshes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import java.util.Comparator;

/** Authored field and veil assets with the actual 36x36 boundary; no world/shader mutation. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class RealityInversionVisuals {
    private RealityInversionVisuals(){ }
    @SubscribeEvent public static void world(RenderLevelStageEvent e){
        if(!SkillMeshes.frame(e))return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        var fields=RealityInversion.fields(mc.level);if(fields.isEmpty())return;
        float partial=e.getPartialTick().getGameTimeDeltaPartialTick(false);double now=mc.level.getGameTime()+partial;
        Vec3 camera=e.getCamera().getPosition();
        // Multiplayer: cap the expensive inner lattice to three nearest fields.
        // Authoritative server inversion and the 36-block boundary are untouched.
        for(var f:fields.stream().filter(field -> now >= field.start() && now < field.end())
                .filter(field -> field.center().distanceToSqr(camera) <= 160D * 160D)
                .sorted(Comparator.comparingDouble(
                        field -> field.center().distanceToSqr(camera))).limit(3).toList()){
            int detail=ShenronVisualBudget.segments(f.center().distanceToSqr(camera));
            if(now>=f.end()||detail==0)continue;
            float fade=ShenronVisualBudget.envelope(now-f.start(),f.end()-f.start(),8,8);
            if(fade<=0)continue;
            Vec3 center=f.center();var owner=mc.level.getEntity(f.entityId());if(owner!=null)center=owner.getPosition(partial);
            var key = new SkillMeshes.Key(f.entityId(), f.start(), 0);
            SkillMeshes.model(SkillMeshes.Asset.COMMAND_WALL, key, center.add(0, -18, 0),
                    SkillMeshes.FORWARD, 18, 36, 18, fade * .42, now - f.start(), SkillMeshes.Priority.CUE);

        }
    }
    @SubscribeEvent public static void particles(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        RealityInversion.fields(mc.level).stream().filter(field -> now >= field.start() && now < field.end())
                .filter(field -> field.center().distanceToSqr(mc.player.position()) < 120 * 120)
                .sorted(Comparator.comparingDouble(field -> field.center().distanceToSqr(mc.player.position())))
                .limit(3).forEach(field -> {
                    var owner = mc.level.getEntity(field.entityId());
                    var center = owner == null ? field.center() : owner.position();
                    var source = new com.bich.shenron.client.renderer.VfxAttachment.World(center.add(0, 1, 0));
                    var key = com.bich.shenron.client.renderer.CombatVfxReceipts.key("shared/dimensional_rift",
                            owner == null ? new java.util.UUID(0, field.entityId()) : owner.getUUID(), field.start(), 36);
                    com.bich.shenron.client.renderer.CombatVfxReceipts.sustain(mc.level, key, source, null, 7.2,
                            0x9bc7ed, .56 * ShenronVisualBudget.envelope(now - field.start(), field.end() - field.start(), 8, 8),
                            com.bich.shenron.world.altar.CovenantClientConfig.REALITY_DISTORTION.get());
                });
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();if(mc.player==null||mc.options.hideGui||!RealityInversion.affected(mc.player))return;
        var gui=e.getGuiGraphics();
        gui.fill(0,0,gui.guiWidth(),gui.guiHeight(),0x0C6736A3);
        gui.drawCenteredString(mc.font,Component.translatable("reality_inversion.shenronvoid.active"),gui.guiWidth()/2,gui.guiHeight()-72,0xFFE5CEFF);
    }
}
