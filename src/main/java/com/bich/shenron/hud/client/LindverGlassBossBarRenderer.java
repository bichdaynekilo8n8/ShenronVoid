package com.bich.shenron.hud.client;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.event.ShenronHealthBarOverlay;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.hud.LindverHudPackets;
import com.bich.shenron.hud.client.LindverHudClientState.State;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

import static com.bich.shenron.hud.client.HudTiming.*;
import static com.bich.shenron.hud.client.HudSprites.*;
import static com.bich.shenron.hud.LindverHudSyncPayload.*;
import static com.bich.shenron.client.event.ShenronHealthBarOverlay.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class LindverGlassBossBarRenderer {
    private static final float X = 184f/1085, Y = 28f/164;
    private static final int[] LEFT = {30,103}, RIGHT = {83,154};
    private LindverGlassBossBarRenderer() {}

    @SubscribeEvent
    public static void onGlass(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if (event.getBossEvent().getName().getContents() instanceof TranslatableContents text
                && LindverHudPackets.PHASE_FOUR_MARKER.equals(text.getKey()))
            ShenronHealthBarOverlay.render(event,true);
    }

    public static void draw(HudBatch h, State s, boolean farewell) {
        var m = s.motion;
        float tick = s.clock();
        int phase = s.sample.laserPhase();
        boolean firing = phase==2, charging = phase==1;
        float pulse = laserPulse(phase,tick);
        float lock = charging && s.sample.has(LOCKED) ? smooth(89,94,tick) : 0;
        float charge = charging ? .15f+.85f*smooth(0,100,tick) : 0;
        float intensity = firing ? .82f+.18f*pulse : charge+.78f*m.recovery;
        float fade = farewell ? ShenronPhase5Rules.farewellOpacity(tick) : 1;
        float alive = farewell ? 1-smooth(0,34,tick) : smooth(0,.01f,m.health);
        int tint = blend(0xe49aff,0xff2374,m.critical);
        if (charging) tint = blend(0xc274ff,0xff243d,smooth(40,85,tick));
        if (firing) tint = 0xe7baff;
        float tilt = m.wing + .076f*m.recoil*(float)Math.sin(9*(1-m.recoil));
        h.opacity = fade;
        h.sprite(BODY,0,10,184,28,0xffffff,1);
        for (int i=0;i<2;i++) h.wing(i,i==0 ? tilt : -tilt,1,alive*(.75f+intensity),m.flow*3.2,tint);
        int hp = farewell ? 0 : (int)(104*m.health);
        int shield = farewell ? 0 : (int)(104*m.armor);
        int consumed=0;
        for (int i=0;i<2;i++) {
            int left=LEFT[i], right=RIGHT[i], end=Math.clamp(left+hp-consumed,left,right);
            h.crop(DEPLETED,179*X,10+64*Y,729*X,27*Y,0xffffff,1,end,right);
            if (!farewell) {
                trail(h,m,left,right,end,21,24,104,consumed);
                highlights(h,s,left,right,end,21,24,tint);
                shield(h,s,left,right,25,shield-consumed,i==0);
            }
            consumed += right-left;
        }
        if (!farewell) {
            dust(h,s,tint,9,true);
            feedback(h,s,true,0xe7baff);
        }
        float crack = farewell ? smooth(2,33,tick) : .86f*m.critical;
        h.sprite(FRACTURE,0,10,184,28,tint,crack);
        float ex=543*X, ey=10+76*Y;
        if (phase!=0) {
            // Integral of two speeds, continuous at the charge acceleration boundary.
            double travel = firing ? (tick-100)/5.8 : tick/17 + Math.max(0,tick-40)/10;
            streams(h,travel,15,169,20,tint,.45f+.55f*intensity,firing);
            if (firing) shock(h,1-pulse,ey,0xfbe2ff,pulse);
        }
        float close = farewell ? smooth(8,32,tick) : Math.max(1-alive,m.blink*(1-intensity));
        float pupil = (1+.13f*(float)Math.sin(m.flow*3))*(1-.56f*m.hitFlash)*(1-.64f*charge);
        h.sprite(IRIS,503*X,10+51*Y,80*X,50*Y,0xffffff,1);
        h.sprite(IRIS_LIGHT,503*X,10+51*Y,80*X,50*Y,tint,.6f*m.critical+.82f*intensity);
        h.center(PUPIL,ex,ey-.28f,8*X*pupil,34*Y,0xffffff,1);
        h.sprite(REFLEX,547*X,10+66*Y,13*X,4*Y,0xffffff,1);
        h.center(GLOW,ex,ey,24,15,tint,(.18f+.23f*wave(m.flow*3)+.55f*intensity)*alive);
        h.center(STAR,ex,ey,13,8,0xffecff,(m.hitFlash+lock)*alive);
        int lid = Math.round(close*8);
        if (lid>0) h.sprite(LID[lid-1],503*X,10+51*Y,80*X,50*Y,0xffffff,1);
        if (lock>0) {
            float size = 24-10*smooth(90,100,tick);
            h.center(RING,ex,ey,size,size,0xffedef,lock);
        }
        if (firing || m.recovery>0) {
            h.center(GLOW,ex,ey,55,22,0xc487ff,intensity);
            h.center(STAR,ex,ey,28+12*pulse,13+4*pulse,0xffffff,intensity);
        }
        if (farewell) {
            h.opacity=1;
            float dissolve = smooth(20,60,tick);
            for (int i=0;i<h.particleLimit;i++) {
                int code=mix(s.seed+i*131);
                float x=7+170*((code&1023)/1024f);
                float y=23+((code>>>10&15)-6)*dissolve;
                h.center(i%3==0?SHARD:SPARK,x+(92-x)*dissolve*.33f,y,3,3,
                        0xde9aff,(float)Math.sin(Math.PI*dissolve));
            }
            soul(h,tick);
        }
    }
    public static void soul(HudBatch h,float tick) {
        float t=smooth(24,100,tick);
        float x=92+8*(float)Math.sin(t*Math.PI*2)*(1-t);
        float y=23-10.8f*t;
        float light=smooth(14,32,tick);
        h.center(GLOW,x,y,22,11,0xd267ff,light);
        h.center(STAR,x,y,9,6,0xffeaff,light);
    }
}
