package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.abyssal.AbyssalBossBar;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DomainHud {
    private static final ResourceLocation[] ICONS = {
            DomainClient.id("textures/mob_effect/abyssal_pressure.png"),
            DomainClient.id("textures/mob_effect/curse_of_ruin.png"),
            DomainClient.id("textures/mob_effect/void_distortion.png")};
    private static final ResourceLocation[] EDGES = {
            DomainClient.id("textures/domain/abyssal_edge.png"),
            DomainClient.id("textures/domain/destruction_edge.png"),
            DomainClient.id("textures/domain/eternity_edge.png")};
    private static final ResourceLocation PULSE=DomainClient.id("textures/particle/void_pulse_core.png");
    private static int bottom;

    private DomainHud() {}

    // Death animations outlive their ServerBossEvent. Stack them below all live rows
    // and reserve the same space for the domain label, regardless of subscriber order.
    public static int nextBossRow() { return Math.max(3, bottom - 2); }

    public static void reserveBossRow(int top, int height) {
        if (height > 0) bottom = Math.max(bottom, top + height + 2);
    }

    @SubscribeEvent public static void before(RenderGuiEvent.Pre event) {
        bottom = 0;
        if (!DomainClient.visuals()) return;
        var v = DomainClient.view(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (v == null) return;
        var g = event.getGuiGraphics();
        float opacity = (float)(v.intensity() * v.power() * (.42 + .1 * v.pulse()) *
                Minecraft.getInstance().options.screenEffectScale().get());
        if(v.kind().closed() && v.field().state()==com.bich.shenron.world.fracture.DomainTimeline.State.FORMING)
            opacity=(float)(.85*smooth(v.age()/v.field().expansionTicks(),.10,.85)*v.intensity());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            g.setColor(1, 1, 1, opacity);
            g.blit(EDGES[v.kind().ordinal()], 0, 0, 0, 0f, 0f, g.guiWidth(), g.guiHeight(), g.guiWidth(), g.guiHeight());
        } finally {
            g.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void bar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        bottom = Math.max(bottom, event.getY() + event.getIncrement() - 7);
    }

    @SubscribeEvent public static void after(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.options.keyPlayerList.isDown()) return;
        var v = DomainClient.view(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (v == null || !v.field().live()) return;
        var g = event.getGuiGraphics();
        int width = g.guiWidth(), height = g.guiHeight();
        if(v.kind().closed() && v.field().state()!=com.bich.shenron.world.fracture.DomainTimeline.State.ACTIVE) {
            g.pose().pushPose();
            try { g.pose().translate(0,0,500); intro(g,v); }
            finally { g.pose().popPose(); }
            return;
        }
        var title = Component.translatable("domain.shenronvoid." + v.field().key());
        var signal = v.field().signal(mc.player);
        var rule = signal == null ? Component.translatable("domain.shenronvoid.rule." + v.field().key())
                : Component.translatable("domain.shenronvoid.skill." + signal.kind().name().toLowerCase(java.util.Locale.ROOT));
        int phase = v.field().energy() == RelicEnergy.ABYSSAL
                ? AbyssalBossBar.phase(v.field().owner(), v.field().phase()) : v.field().phase();
        var status = v.field().state() == com.bich.shenron.world.fracture.DomainTimeline.State.FORMING
                ? Component.translatable("domain.shenronvoid.forming", Math.clamp((int)(v.age() * 100 / v.field().expansionTicks()), 0, 100))
                : Component.translatable("domain.shenronvoid.phase", phase, rule);
        int rgb = v.kind().color();
        if (!v.kind().closed() && v.entry() < 50) {
            int alpha = (int)(255 * smooth(v.entry(), 0, 6) * (1 - smooth(v.entry(), 40, 50)));
            if (alpha < 5) return;
            float scale = Math.min(1.65f, (width - 32f) / Math.max(1, mc.font.width(title)));
            float y = Math.max(bottom + 2, height * .38f - 6);
            if (y + 10 * scale < height * .5f - 3) {
                g.pose().pushPose();
                g.pose().translate(width / 2f, y, 0);
                g.pose().scale(scale, scale, 1);
                g.drawString(mc.font, title, -mc.font.width(title) / 2, 0, alpha << 24 | rgb, true);
                g.pose().popPose();
                return;
            }
        }
        // Follow actual rendered increments, including replacement boss bars and other mods.
        int y = Math.max(5, bottom + 1);
        if (mc.player.getActiveEffects().size() > 2 && y < 55) y = 55;
        int statusWidth = mc.font.width(status);
        int nameWidth = mc.font.width(title);
        int total = 24 + nameWidth + statusWidth;
        int available = Math.max(42, width - (y < 55 ? 134 : 24));
        float scale = Math.min(.83f, (float)available / total);
        boolean compact = scale < .59f || y + 13 > height / 2 - 6;
        if (compact) {
            total = 18 + Math.max(nameWidth, statusWidth);
            scale = Math.min(.74f, (float)available / total);
        }
        if (y + 19 * scale >= height / 2 - 4) return;
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(width / 2f - total * scale / 2, y, 0);
            pose.scale(scale, scale, 1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.blit(ICONS[v.kind().ordinal()], 0, compact ? 2 : 0, 14, 14, 0, 0, 18, 18, 18, 18);
            RenderSystem.disableBlend();
            g.drawString(mc.font, title, 18, compact ? 0 : 3, 0xff000000 | rgb, true);
            g.drawString(mc.font, status, compact ? 18 : nameWidth + 24, compact ? 10 : 3, 0xffd5dae3, true);
        } finally {
            pose.popPose();
        }
    }

    private static void intro(net.minecraft.client.gui.GuiGraphics g, DomainClient.View v) {
        var font=Minecraft.getInstance().font;
        double u=v.age()/v.field().expansionTicks();
        int w=g.guiWidth(),h=g.guiHeight(),rgb=v.kind().color();
        double show=smooth(u,0,.035)*(1-smooth(u,.1,.16));
        if(show>.02) {
            String label="BÀNH TRƯỚNG LÃNH ĐỊA";
            String name=v.kind()==RelicEnergy.ABYSSAL?"THÁNH ĐỊA VỰC THẲM":"NGAI TÀN DIỆT";
            float scale=(float)Math.min(Math.min(1.52+.12*smooth(u,0,.12),h/46.0),
                    (w-14.0)/Math.max(font.width(label),font.width(name)));
            g.pose().pushPose();
            g.pose().translate(w*.5,h*.46,0);
            g.pose().scale(scale,scale,1);
            int alpha=(int)(255*show)<<24;
            g.drawCenteredString(font,label,0,-12,alpha|0xffffff);
            g.drawCenteredString(font,name,0,3,alpha|rgb);
            g.pose().popPose();
        }
        double dark=smooth(u,.85,1)*(1-smooth(v.age()-v.field().expansionTicks(),0,30));
        if(dark<.01 || !DomainClient.visuals()) return;
        g.fill(0,0,w,h,(int)(dark*249)<<24);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            int count=v.kind()==RelicEnergy.ABYSSAL?1:3;
            for(int i=0;i<count;i++) {
                int size=Math.max(8,(int)(Math.min(w,h)*(.09+.018*v.pulse())));
                int x=w/2-size/2+(i-count/2)*size;
                int y=h/2-size/2+(i==count/2?0:size/4);
                g.setColor((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,(float)dark);
                g.blit(PULSE,x,y,0,0f,0f,size,size,size,size);
            }
        } finally { g.setColor(1,1,1,1); RenderSystem.disableBlend(); }
    }
}
