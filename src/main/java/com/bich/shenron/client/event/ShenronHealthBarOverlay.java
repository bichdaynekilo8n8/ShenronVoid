package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.hud.client.*;
import com.bich.shenron.hud.client.LindverHudClientState.State;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import static com.bich.shenron.hud.client.HudSprites.*;
import static com.bich.shenron.hud.client.HudTiming.*;
import static com.bich.shenron.hud.LindverHudSyncPayload.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ShenronHealthBarOverlay {
    private static final int HUD_WIDTH = 184;
    private static final Component SHENRON = Component.literal(ShenronPhaseHudLabels.title(1,false)).withStyle(ChatFormatting.BOLD);
    private static final Component LINDVER = Component.literal(ShenronPhaseHudLabels.title(4,false)).withStyle(ChatFormatting.BOLD);
    private ShenronHealthBarOverlay() {}

    @SubscribeEvent
    public static void renderHealthBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        var boss = event.getBossEvent();
        if (boss.getName().getContents() instanceof TranslatableContents t
                && "boss.shenronvoid.name".equals(t.getKey())) render(event, false);
    }

    public static void render(CustomizeGuiOverlayEvent.BossEventProgress event, boolean glass) {
        event.setCanceled(true);
        event.setIncrement(0);
        State s = LindverHudClientState.get(event.getBossEvent().getId());
        if (s == null || s.sample.has(GLASS) != glass) return;
        var p = s.sample;
        s.frame(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        boolean death = p.has(DEATH), last = p.has(FINAL);
        float tick = s.clock();
        if (death && tick >= 48) return;
        GuiGraphics gui = event.getGuiGraphics();
        int w = Math.max(1, Math.min(HUD_WIDTH, gui.guiWidth()-16));
        float scale = w/(float)HUD_WIDTH;
        int x = (gui.guiWidth()-w)/2, y = Math.max(0, event.getY()-12);
        boolean farewell = s.ritual() && tick < ShenronPhase5Rules.FAREWELL_END;
        int quality = Minecraft.getInstance().options.graphicsMode().get()==GraphicsStatus.FAST ? 10 : 24;
        float spacing = glass ? 34 : farewell ? 34+10*smooth(0,60,tick) : last || death && tick<12 ? 52 : 44;
        event.setIncrement(Math.max(event.getIncrement(), Math.round(spacing*scale)));
        float opacity = death ? 1-smooth(2,36,tick) : 1;
        try (HudBatch h = new HudBatch(gui, x, y, scale, quality)) {
            h.opacity = opacity;
            if (glass || farewell) {
                LindverGlassBossBarRenderer.draw(h,s,farewell);
            } else {
                float hp = last ? RealityRules.rageProgress(tick) : p.has(CINEMATIC | DEATH)
                        ? LindverHudMotion.clamp(p.hp()) : LindverHudMotion.clamp(event.getBossEvent().getProgress());
                float shield = p.has(CINEMATIC | FINAL | DEATH) ? LindverHudMotion.clamp(p.armor()) : s.motion.armor;
                if (s.ritual() && tick < ShenronPhase5Rules.MATERIALIZE_END) {
                    float reveal = ShenronPhase5Rules.materializationOpacity(tick);
                    h.opacity = smooth(0,.25f,reveal);
                    h.clipRight = 92*reveal;
                    bar(h,s,hp,shield);
                    h.clipLeft = 184-h.clipRight; h.clipRight = 184;
                    bar(h,s,hp,shield);
                    h.clipLeft = 0; h.opacity = 1;
                } else bar(h,s,hp,shield);
                if (p.phase()==5) ShenronPhase5HudEffects.render(h,s,hp,shield);
                if (p.phase()==3 && !death) {
                    h.flush();
                    ShenronPhase3HudEffects.glint(gui, 17, 16, 167, 18, 22, 162, 19);
                }
            }
            h.finishSprites();
            float titleAlpha = farewell ? ShenronPhase5Rules.farewellOpacity(tick)
                    : s.ritual() ? smooth(60,88,tick) : opacity;
            if (titleAlpha>.02f) renderGothicTitle(gui, event.getY(), s.titleAnimation.seconds(),
                    farewell ? 4 : p.phase(), titleAlpha);
            if (p.restoring()) {
                int seconds = p.restorationSeconds();
                Component text = Component.translatable("hud.shenronvoid.restoration", seconds, p.restorationSwords());
                Font font = Minecraft.getInstance().font;
                int line = y + Math.round(40*scale);
                gui.drawString(font, text, (gui.guiWidth()-font.width(text))/2, line,
                        seconds <= 5 ? 0xffffc38a : 0xffead4ff, true);
                event.setIncrement(Math.max(event.getIncrement(), Math.round(44*scale)+12));
            } else if (last || death && tick<12 && p.phase()==5) {
                countdown(gui, y + Math.round(38*scale),
                        last ? remaining(p.clock(), RealityRules.RAGE_TICKS) : 0);
            }
        }
    }

    private static void bar(HudBatch h, State s, float hp, float armor) {
        var m = s.motion;
        int phase = s.sample.phase();
        boolean rage = s.sample.has(FINAL | DEATH), active = !s.sample.has(CINEMATIC | FINAL | DEATH);
        float t = s.clock();
        float gold = s.ritual() ? smooth(220,300,t) : 1;
        float red = s.sample.has(DEATH) ? 1 : m.rage;
        int tint = phase==2 ? blend(0xc95bff,0xff214c,m.rage) : phase==3 ? 0xc7ebff
                : phase==5 ? (rage ? blend(0xffce68,0xff3027,red) : blend(0xc17aff,0xffce68,gold)) : 0xf79bff;
        float breath = wave(m.flow*Math.PI*.5);
        float power = phase==1 ? .21f : phase==2 ? .30f+.18f*m.rage : phase==3 ? .35f+.34f*m.cast : .42f;
        int end = ShenronPhase5HudEffects.fillEnd(17,167,hp);
        // A second, dimmer reflected light follows the natural contour of the horn.
        for (int side=0;side<2;side++)
            h.center(GLOW,side==0?10:174,16,30,34,tint,power*(.32f+.48f*breath));
        h.sprite(BASE,0,0,184,36,0xffffff,1);
        if (active) trail(h,m,17,167,end,16,18,150,0);
        h.crop(HP,17,16,150,2,0xffffff,1,17,end);
        if (phase==2 || rage || phase==3) {
            float wash = rage ? .86f*red : phase==3 ? .48f : .45f+.32f*m.rage;
            h.crop(RAIL[2],17,16,150,2,rage ? 0xff251b : tint,wash,17,end);
        }
        if (!s.sample.has(DEATH)) highlights(h,s,17,167,end,16,18,tint);
        h.sprite(FRAME,0,0,184,36,0xffffff,1);
        h.sprite(RIM,0,0,184,36,tint,power*(.45f+.45f*breath));
        for (int side=0;side<2;side++) {
            float x = side==0 ? 0 : 158.125f;
            float glow = power*(.5f+.7f*breath)+m.hitFlash*.33f;
            h.sprite(HORN[side],x,0,25.875f,36,tint,glow*(phase==5 ? .58f : .82f));
            if (phase==2 || phase==3 || phase==5) {
                int frame = (int)(m.flow*11)%8;
                h.sprite(CRACK[side*8+frame],x,0,25.875f,36,tint,.76f);
                h.center(GLOW,side==0?10:174,16,28,29,tint,glow*.45f);
            }
            if (phase==5) {
                h.sprite(GILT[side],x,0,25.875f,36,rage ? blend(0xffca52,0xff5b22,red) : 0xffca52,.76f*gold);
                h.center(RUNE[(int)(m.flow*.9+side)%4],side==0?9:175,16,4,5,0xffeb92,.9f*gold);
            }
        }
        shield(h,s,22,162,19,(int)(140*armor),true);
        if (phase>=2 && !s.sample.has(DEATH)) streams(h,m.flow,16,168,14.6f,tint,.74f+m.cast*.26f,false);
        if (phase==2 && m.rage>0) shock(h,cycle(m.flow*.65),17,tint,.62f*m.rage);
        if (phase==3) ShenronPhase3HudEffects.arcs(h,s,0xbceaff,1);
        if (phase<5) dust(h,s,tint,phase==1 ? 4 : 9,false);
        if (active) feedback(h,s,false,phase==3 ? 0x9dbbff : 0x81ffff);
    }

    public static void trail(HudBatch h, LindverHudMotion m, int left,int right,int end,int top,int bottom,int total,int consumed) {
        int count = (int)(total*m.trail)-consumed;
        h.crop(RAIL[2],left,top,right-left,bottom-top,0xffcee9,.69f*m.trailAlpha,end,Math.min(right,left+count));
    }
    public static void highlights(HudBatch h,State s,int left,int right,int end,int top,int bottom,int tint) {
        if (end<=left) return;
        var m = s.motion;
        float width = end-left;
        float pos = left-14+(width+28)*cycle(m.flow*.32);
        h.flow(left,right,top,bottom-top,end,-m.flow*.24,tint,.42f);
        h.crop(SWEEP,pos-17,top,34,bottom-top,0xfff8ff,.9f,left,end);
        h.crop(RAIL[2],left,top,right-left,bottom-top,0xffcddd,m.hitFlash*.85f,left,end);
        h.crop(SWEEP,end-22,top,28,bottom-top,0xccfff1,m.heal,left,end);
        for (int i=0;i<3;i++) {
            double stage=m.flow*.72+i*.337;
            float f=cycle(stage);
            float px=left+width*((mix(s.seed+(int)stage*23+i*71+left)&1023)/1024f);
            h.crop(STAR,px-3,top-1,6,bottom-top+2,0xffffff,bell((f-.5f)/.22f),left,end);
        }
    }
    public static void shield(HudBatch h,State s,int left,int right,int y,int count,boolean rune) {
        var m = s.motion;
        float end = Math.min(right,left+Math.max(0,count));
        h.sprite(RAIL[0],left,y,right-left,1,0xffffff,1);
        h.crop(RAIL[1],left,y,right-left,1,0xffffff,1,left,end);
        h.flow(left,right,y,1,end,-m.flow*.42,0xffffff,.88f);
        h.crop(SWEEP,end-24,y,30,1,0xffffff,m.recharge,left,end);
        if (m.impact>0) h.crop(SWEEP,end-(1-m.impact)*(end-left)-12,y-1,24,3,0xbaffff,m.impact,left,end);
        if (rune) h.center(STAR,left-8,y+.5f,8,8,0x94faff,end>left ? .8f+.2f*wave(m.flow*4) : .21f);
    }
    public static void feedback(HudBatch h,State s,boolean glass,int tint) {
        var m=s.motion;
        if (m.breakFlash>0) {
            float t=1-m.breakFlash;
            shock(h,t,glass?25:19,tint,1);
            for (int i=0;i<4;i++) h.center(RUNE[i], 18+i*49, (glass?25:19)+t*6,5,5,tint,m.breakFlash);
            if (s.sample.phase()==3) h.center(ARC[(int)(t*5)],92,21,157,9,0xb0ecff,m.breakFlash);
        }
        if (m.recharge>0) streams(h,m.flow*1.7,20,164,glass?26:20,0xafffff,m.recharge,false);
        s.particles.render(h,m,s.seed,glass,tint);
    }
    public static void shock(HudBatch h,float t,float y,int color,float power) {
        h.center(WAVE,92,y,20+174*smooth(0,1,t),4+18*t,color,power*(1-t*t));
    }
    public static void streams(HudBatch h,double time,float left,float right,float y,int color,float alpha,boolean reverse) {
        for (int i=0;i<2;i++) {
            float f=cycle(time*.58+i*.5);
            float strength=alpha*(float)Math.sin(f*Math.PI);
            float d=(right-left)*.5f*(reverse?f:1-f);
            for (int sign=-1;sign<=1;sign+=2) {
                float x=(left+right)*.5f+sign*d;
                h.center(GLOW,x,y,26,5,color,strength*.8f);
                h.center(STAR,x,y,8,4,0xffffff,strength);
            }
        }
    }
    public static void dust(HudBatch h,State s,int tint,int count,boolean glass) {
        for (int i=0;i<Math.min(count,h.particleLimit);i++) {
            double age=s.motion.flow*(.42+i%4*.046)+i*.618;
            float f=cycle(age);
            int bits=mix(s.seed+i*743+(int)age*31);
            float u=(bits&1023)/1024f;
            float x=(glass ? (i%2==0?2:154)+u*28 : 16+u*152)+f*((bits>>>12&7)-3);
            float y=glass ? 22+15*f : 29-8*f+3*(i%2);
            float size=i%3==0?4:2.5f;
            h.center(i%3==0?STAR:SHARD,x,y,size,size,tint,.87f*bell((f-.5f)/.27f));
        }
    }
    private static final Component[] TIMES = new Component[remaining(0, RealityRules.RAGE_TICKS) + 1];
    private static void countdown(GuiGraphics gui, int y, int seconds) {
        Component text = TIMES[seconds];
        if (text==null) TIMES[seconds] = text = Component.translatable(ShenronPhaseHudLabels.SURVIVE, seconds);
        var font = Minecraft.getInstance().font;
        gui.drawString(font,text,(gui.guiWidth()-font.width(text))/2,y,seconds<=5?0xffffbe68:0xffffe3a0,true);
    }

    /** Small outlined Gothic pixel lettering, centered above the intact bar. */
    private static void renderGothicTitle(GuiGraphics graphics, int bossBarY,
                                          double seconds, int phase, float opacity) {
        Font font = Minecraft.getInstance().font;
        Component title = phase==4 ? LINDVER : SHENRON;
        int alpha = Math.round(255*opacity)<<24;
        // Slight breathing is independent from the health-fill animation.
        int textWidth = font.width(title);
        float scale = Math.min(0.715F,
                Math.max(0.4F, (graphics.guiWidth() - 18.0F) / Math.max(1, textWidth)))
                + (float) Math.sin(seconds * 2.1D) * 0.008F;
        int originY = Math.max(2, bossBarY - 9);
        int x = -textWidth / 2;

        // A tight 1px dark-purple outline stays attached to the glyphs; unlike
        // the old full-size shadow, it cannot scatter particles around the HUD.
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(graphics.guiWidth() / 2.0F,
                    (float) originY, 0.0F);
            graphics.pose().scale(scale, scale, 1.0F);
            int outline = alpha | 0x310C45;
            graphics.drawString(font, title, x - 1, 0, outline, false);
            graphics.drawString(font, title, x + 1, 0, outline, false);
            graphics.drawString(font, title, x, -1, outline, false);
            graphics.drawString(font, title, x, 1, outline, false);

            float pulse = (float) (0.5D + 0.5D * Math.sin(seconds * 1.9D));
            int green = 222 + Math.round(22.0F * pulse);
            int mainColor = alpha | 0xFF0000 | (green << 8) | 0xFF;
            graphics.drawString(font, title, x, 0, mainColor, false);
        } finally {
            graphics.pose().popPose();
        }

        // A narrow silver flash travels across the glyphs only. The scissor
        // is set in GUI coordinates outside the scaled text pose, preventing
        // stray lines or rectangular glare around the lettering.
        int drawnWidth = Math.max(1, Math.round(textWidth * scale));
        int textLeft = (graphics.guiWidth() - drawnWidth) / 2;
        int sweepLeft = textLeft - 4 + (int) ((seconds * 15.0D) % (drawnWidth + 8));
        int shineLeft = Math.max(textLeft, sweepLeft);
        int shineRight = Math.min(textLeft + drawnWidth, sweepLeft + 3);
        if (shineRight > shineLeft) {
            graphics.enableScissor(shineLeft, originY - 1,
                    shineRight, originY + Math.max(1, Math.round(font.lineHeight * scale)) + 2);
            try {
                graphics.pose().pushPose();
                try {
                    graphics.pose().translate(graphics.guiWidth() / 2.0F,
                            (float) originY, 0.0F);
                    graphics.pose().scale(scale, scale, 1.0F);
                    graphics.drawString(font, title, x, 0, alpha | 0xFFFFFF, false);
                } finally {
                    graphics.pose().popPose();
                }
            } finally {
                graphics.disableScissor();
            }
        }
    }

}
