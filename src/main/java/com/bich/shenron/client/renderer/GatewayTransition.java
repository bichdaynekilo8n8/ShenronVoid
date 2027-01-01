package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Travel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import static com.bich.shenron.world.fracture.GatewayRitualTimeline.ease;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class GatewayTransition {
    private static final ResourceLocation VEIL = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,
            "textures/vfx/gateway/eclipse_crossing.png");
    private static final ResourceLocation TUNNEL=ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID,
            "textures/vfx/gateway/trinity_tunnel.png");
    private static final long COVER = 250, REVEAL = 420, TIMEOUT = 3600;
    private static ClientLevel origin;
    private static long started = -1, reveal = -1;
    private static boolean arrived;
    private static double revealFrom;

    private GatewayTransition() {}

    public static void receive(Travel travel) {
        long now = Util.getMillis();
        if (travel == Travel.START) {
            started = now;
            reveal = -1;
            arrived = false;
            var mc=Minecraft.getInstance();
            origin=mc.level;
            if (mc.player!=null) SpatialSoundController.one(0x5452494e495459L,"gateway.snap",mc.player.getEyePosition(),
                    .39,.85,15,SpatialSoundController.Bus.PORTAL,SpatialSoundController.Priority.MOVING,10);
        } else if (started >= 0) {
            if (travel == Travel.ARRIVE) arrived = true;
            else fade(now);
        }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post ignored) {
        if (started < 0) return;
        var mc = Minecraft.getInstance();
        long now = Util.getMillis();
        if (reveal >= 0) {
            if (now - reveal >= REVEAL) clear();
        } else if (now - started >= TIMEOUT || arrived && mc.player != null && mc.level != origin
                && mc.level != null && mc.level.hasChunkAt(mc.player.blockPosition())
                && !(mc.screen instanceof ReceivingLevelScreen)) fade(now);
    }

    private static void fade(long now) {
        if (reveal >= 0) return;
        revealFrom = ease(now - started, 0, COVER);
        reveal = now;
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Pre event) {
        if (!(Minecraft.getInstance().screen instanceof ReceivingLevelScreen)) draw(event.getGuiGraphics());
    }

    @SubscribeEvent public static void loading(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof ReceivingLevelScreen) draw(event.getGuiGraphics());
    }

    private static void draw(GuiGraphics graphics) {
        if (started < 0) return;
        long now = Util.getMillis();
        float opacity = (float) (reveal < 0 ? ease(now - started, 0, COVER)
                : revealFrom * (1 - ease(now - reveal, 0, REVEAL)));
        if (opacity <= .001f) return;
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        graphics.flush();
        graphics.fill(0, 0, width, height, Math.round(opacity * 235) << 24 | 0x100819);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.setColor(1, 1, 1, opacity * (GatewayVfx.reduced() ? .38f : .7f));
        try {
            graphics.blit(VEIL,0,0,width,height,0,0,256,256,256,256);
            if (!GatewayVfx.reduced()) {
                var pose=graphics.pose();
                pose.pushPose();
                try {
                    pose.translate(width*.5,height*.5,0);
                    double age=(now-started)/1000.0;
                    pose.mulPose(com.mojang.math.Axis.ZP.rotation((float)(.17*Math.sin(age*3.1))));
                    int size=(int)(Math.hypot(width,height)*(1+.33*ease(age,.02,.62)));
                    graphics.setColor(.84f,.66f,1,opacity*.66f);
                    graphics.blit(TUNNEL,-size/2,-size/2,size,size,0,0,256,256,256,256);
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            graphics.setColor(1, 1, 1, 1);
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut ignored) {
        clear();
    }

    private static void clear() {
        origin = null;
        started = reveal = -1;
        arrived = false;
    }
}
