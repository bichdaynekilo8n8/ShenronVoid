package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Travel;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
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
        graphics.fill(0,0,width,height,Math.round(opacity*234)<<24 | 0x0a0816);
        boolean reduced=GatewayVfx.reduced();
        double seconds=(now-started)/1000.0;
        float cx=width*.5f, cy=height*.48f;
        double span=Math.hypot(cx,cy);
        var pose=graphics.pose().last().pose();
        graphics.flush();
        try (var storage = new ByteBufferBuilder(6144)) {
            var batch = MultiBufferSource.immediate(storage);
            var out = batch.getBuffer(RenderType.gui());
            for (int i=0;i<(reduced ? 26 : 88);i++) {
                double lane=GatewayLightningVfx.unit(i*43L);
                double angle=lane*Math.TAU;
                double depth=(GatewayLightningVfx.unit(i*91L+6)+seconds*(reduced?.42:.83))%1;
                double start=Math.pow(depth,2.5)*span*1.08;
                double tail=Math.max(0,start-(3+32*depth*depth)*(reduced?.43:1));
                double gain=opacity*Math.sin(depth*Math.PI)*(.4+.6*lane);
                int rgb=i%7==0 ? 0xf1ab6b : i%5==0 ? 0x65d9c5 : 0xb996ef;
                streak(out,pose,cx,cy,angle,start,tail,.42+depth*1.3,rgb,gain);
            }
            batch.endBatch();
        }
    }

    private static void streak(VertexConsumer out, Matrix4f pose, float cx, float cy, double angle,
                               double head, double tail, double halfWidth, int color, double gain) {
        float x=(float)Math.cos(angle), y=(float)Math.sin(angle);
        float dx=(float)(y*halfWidth), dy=(float)(-x*halfWidth);
        float ax=cx+(float)(head*x), ay=cy+(float)(head*y);
        float bx=cx+(float)(tail*x), by=cy+(float)(tail*y);
        int alpha=(int)(255*gain);
        out.addVertex(pose,ax-dx,ay-dy,1).setColor(alpha<<24 | color);
        out.addVertex(pose,ax+dx,ay+dy,1).setColor(alpha<<24 | color);
        out.addVertex(pose,bx+dx,by+dy,1).setColor(color);
        out.addVertex(pose,bx-dx,by-dy,1).setColor(color);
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
