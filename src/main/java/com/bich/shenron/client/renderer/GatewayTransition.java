package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.UnknownGatewayPacket.Travel;
import net.minecraft.Util;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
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
                && mc.level != null && ChunkAvailability.hasChunk(mc.level, mc.player.blockPosition())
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
        graphics.fill(0,0,width,height,Math.round(opacity*245)<<24 | 0x0b0719);
        graphics.flush();
        var matrix = graphics.pose().last().pose();
        var out = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR);
        double time=(now-started)/1000.0;
        double range=Math.hypot(width,height)*.63;
        int count=GatewayVfx.reduced()?36:100;
        for (int i=0;i<count;i++) {
            long seed=12721L*i+7307;
            double phase=GatewayLightningVfx.unit(seed)*Math.TAU;
            double path=GatewayLightningVfx.unit(seed+51);
            double depth=1-((time*(.57+.18*path)+GatewayLightningVfx.unit(seed+188))%1);
            double radius=(.12+.91*path)*range;
            double shift=.27*Math.sin(time*1.4+depth*3.1);
            Vec3 at=perspective(width,height,radius,phase+shift,depth);
            Vec3 trail=perspective(width,height,radius,phase+shift-.026,Math.min(1,depth+.11+path*.15));
            Vec3 side=new Vec3(-Math.sin(phase+shift),Math.cos(phase+shift),0);
            double fade=(1-ease(depth,.63,1))*ease(depth,0,.12);
            int rgb=path>.83?0xf4e8ff:path>.49?0xb681ff:0x5d9dd1;
            GatewayRiftMesh.line(out,matrix,at,trail,side,.55+1.35*(1-depth),rgb,opacity*fade*.78);
        }
        for (int i=0;i<8;i++) {
            double depth=1-((time*.44+i*.125)%1);
            double radius=range*.76;
            int vertices=30;
            for (int j=0;j<vertices;j++) {
                double a=j*Math.TAU/vertices+depth*.67, b=(j+1)*Math.TAU/vertices+depth*.67;
                Vec3 from=perspective(width,height,radius*(1+.11*Math.sin(a*3)),a,depth);
                Vec3 to=perspective(width,height,radius*(1+.11*Math.sin(b*3)),b,depth);
                double alpha=opacity*.22*(1-ease(depth,.52,1))*ease(depth,0,.15);
                GatewayRiftMesh.line(out,matrix,from,to,new Vec3(Math.cos(a),Math.sin(a),0),
                        1.5+2.1*(1-depth),i%3==0?0xcc82ff:0x7356c2,alpha);
            }
        }
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        try {
            com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
            com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(out.buildOrThrow());
        } finally {
            com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        }
    }

    private static Vec3 perspective(int width, int height, double radius, double angle, double depth) {
        double scale=.16/(.15+depth*depth);
        return new Vec3(width*.5 + radius*Math.cos(angle)*scale, height*.5 + radius*Math.sin(angle)*scale, 0);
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
