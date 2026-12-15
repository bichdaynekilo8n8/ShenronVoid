package com.bich.shenron.client.event;

import com.bich.shenron.combat.RealityRules;
import com.bich.shenron.combat.ShenronPhase5Rules;
import com.bich.shenron.combat.ShenronPhase5Ritual;
import com.bich.shenron.hud.client.HudBatch;
import com.bich.shenron.hud.client.LindverGlassBossBarRenderer;
import com.bich.shenron.hud.client.LindverHudClientState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import static com.bich.shenron.hud.client.HudTiming.*;
import static com.bich.shenron.hud.client.HudSprites.*;
import static com.bich.shenron.hud.LindverHudSyncPayload.*;
import static com.bich.shenron.client.event.ShenronHealthBarOverlay.*;

public final class ShenronPhase5HudEffects {
    private static final Registry STATES = new Registry();
    private ShenronPhase5HudEffects() {}
    public static void world(Object level) { STATES.world(level); }
    public static void remove(UUID bar) { STATES.entries.remove(bar); }

    // Left to right: paired greaves, gauntlets, pauldrons, waist, back, crest, crown, chest.
    private static final int[] ORDER = {1,6,8,2,4,10,9,3,7,5,0};

    static void render(HudBatch h, LindverHudClientState.State hud, float hp, float armor) {
        var p = hud.sample;
        var m = hud.motion;
        boolean ritual = hud.ritual(), death = p.has(DEATH), rage = p.has(FINAL);
        float tick = hud.clock();
        State s = STATES.get(p.barId(),hud.seed);
        double time = hud.titleAnimation.seconds();
        s.observe(p.hp(), p.armor(), ritual, rage, death, rage ? RealityRules.rageProgress(tick) : 0, time);
        s.advance(time);
        if (death) {
            h.opacity=1;
            ashes(h,tick,s.seed);
            return;
        }
        float gold = ritual ? smooth(220,300,tick) : 1;
        float heartbeat = m.beat;
        float compression = 0;
        int tint = blend(0xffce65,0xfff6cf,1-smooth(.38f,.72f,hp));
        tint = blend(tint,0xf673ff,1-smooth(.38f,.42f,hp));
        tint = blend(tint,0xff386c,1-smooth(.28f,.32f,hp));
        tint = blend(tint,0xc20326,1-smooth(.13f,.17f,hp));
        int seconds = remaining(p.clock(), RealityRules.RAGE_TICKS);
        float cracks = rage ? smooth(300,600,tick) : 0;
        float tremor = rage ? smooth(600,820,tick) : 0;
        if (ritual) {
            if (tick<100) { LindverGlassBossBarRenderer.soul(h,tick); return; }
            heartbeat=0;
            for (int i=0;i<3;i++) heartbeat+=bell((tick-ShenronPhase5Ritual.heartbeatTick(i))/3.8f);
            tint=blend(0xe198ff,0xffd15b,gold);
            compression = ShenronPhase5Rules.compression(tick)*(1-smooth(380,398,tick));
            if (tick>=ShenronPhase5Rules.RELEASE) {
                float f=(tick-ShenronPhase5Rules.RELEASE)/20;
                shock(h,f,16,0xffec96,1);
                h.center(STAR,92,14,52,13,0xfffdee,1-f);
            }
            if (tick>=220 && tick<300) {
                float d=78*gold;
                for (int side=-1;side<=1;side+=2) h.center(GLOW,92+side*d,16,29,8,0xffda72,.93f);
            }
            if (tick>=300 && tick<380) streams(h,tick*.13,13,171,15,0xfff6a2,1,false);
        } else if (rage) {
            heartbeat *= 1+.38f*cracks;
            tint=blend(0xffbc42,0xff251b,.45f+.42f*wave(time*9));
            h.sprite(SEGMENTS,17,15,150,4,0xffffff,1);
            h.sprite(RIM,0,0,184,36,0xff3514,m.rage*(.28f+.42f*smooth(0,300,tick)));
            h.center(GLOW,92,16,182,8,0xff3619,.18f+.19f*heartbeat);
            if (seconds<=5) {
                for (int i=0;i<5;i++) {
                    float x=92+6*(i-2);
                    h.center(GEM[0],x,33,4.5f,6,0xffcf68,i<seconds ? 1 : .17f);
                    if (i<seconds) h.center(STAR,x,33,8,6,0xffeb6f,.8f);
                }
            }
        }
        float impact=s.envelope(s.impactAt,.25)*s.impactStrength;
        int armorEnd=fillEnd(22,162,armor);
        if (impact>0) h.crop(WAVE,22,17,140,6,0xaaffff,impact,22,armorEnd);
        float heal=s.envelope(s.rebirthAt,.28);
        if (heal>0) h.crop(RAIL[2],22,19,140,1,0xeaffff,heal,
                fillEnd(22,162,s.rebirthFrom),Math.min(armorEnd,fillEnd(22,162,s.rebirthTo)));
        h.center(STAR,fillEnd(17,167,hp),17,13,6,0xffbeef,s.envelope(s.damageAt,.28)*s.damageStrength);
        h.sprite(RIM,0,0,184,36,tint,.52f*heartbeat+compression*.25f+s.envelope(s.rageAt,.45));
        h.center(GLOW,92,14,23+33*compression,9,tint,.52f+heartbeat*.5f);
        h.center(STAR,92,12.2f,12+13*heartbeat,6+3*heartbeat,0xfff6d2,.72f+heartbeat+compression);
        h.center(CROWN,92,12.45f,75,6.4f,rage?0xff7736:0xffffff,ritual?smooth(160,188,tick):1);
        for (int i=0;i<11;i++) {
            int order=ORDER[i];
            float lock=ritual ? lock(order,tick) : 1;
            float burst=ritual ? bell((tick-178-4*order)/2.2f) : 0;
            float distance=Math.abs(i-5)/5f;
            float x=92+(i-5)*7f+(float)Math.sin(time*27+i*5)*.44f*tremor;
            float y=12.55f+distance*.45f+.20f*(float)Math.sin(time*2.4+i)
                    +tremor*.45f*(float)Math.cos(time*24+i*3);
            float w=i==5?6.2f:4.75f;
            float height=i==5?6.35f:5.15f;
            h.center(GEM[0],x,y,w,height,0x945ca8,.55f*(1-lock));
            y-=1.3f*(1-lock);
            h.center(GLOW,x,y,11,7,tint,lock*(.46f+.38f*heartbeat));
            h.center(GEM[0],x,y,w,height,rage ? blend(0xffffff,0xff8253,m.rage) : 0xffffff,lock);
            if (i==5 && ritual) h.center(STAR,x,y,9,6,0xfff2cc,1-lock);
            h.center(GEM[2],x,y,w,height,0xffdd76,lock*(.55f+.4f*wave(i+time*3)));
            h.center(GEM[1],x,y,w,height,tint,lock*(.75f+.25f*heartbeat));
            h.center(STAR,x,y,7,5,0xfff9d8,burst+lock*heartbeat*.64f);
            if (rage) {
                h.center(GEM[3],x,y,w,height,0xffec79,cracks);
                float f=cycle(time*.94+i*.618);
                h.center(SPARK,x+1,y+f*5,3,3,0xff7744,cracks*bell((f-.45f)/.26f));
            }
        }
        if (!ritual) {
            ShenronPhase3HudEffects.arcs(h,hud,tint,.57f+.3f*s.intensity());
            dust(h,hud,tint,rage?14+(int)(10*tremor):8,false);
            for (int i=0;i<Math.min(h.particleLimit,State.PARTICLE_LIMIT);i++) if (s.life[i]>0) {
                float age=(float)((s.time-s.born[i])/s.life[i]);
                float x=s.shard[i]?14+s.px[i]:20+144*s.px[i];
                float y=s.shard[i]?19+s.py[i]:26+s.py[i];
                h.center(s.shard[i]?SHARD:SPARK,x,y,4,4,s.shard[i]?0xbfffff:tint,
                        s.shard[i]?1-age:bell((age-.5f)/.28f));
            }
        }
    }

    private static void ashes(HudBatch h,float tick,int seed) {
        float f=smooth(0,48,tick);
        h.center(STAR,92,13,44,12,0xffe89b,1-smooth(0,12,tick));
        for (int i=0;i<11;i++) {
            float t=smooth(i%4,27,tick), x=92+7*(i-5);
            h.center(SHARD,x+(x-92)*t*.8f,13+13*t*t-4*t,5,5,0xffae5e,1-t);
        }
        for (int i=0;i<h.particleLimit;i++) {
            int r=mix(seed+i*311);
            float x=7+(r&1023)*.163f;
            float y=17+(r>>>12 & 7)-f*(3+(r>>>16 & 7));
            h.center(i%4==0?SHARD:SPARK,x+f*((r>>>6 & 15)-8),y,3,3,
                    blend(0xffbd53,0x805163,f),bell((f-.42f)/.31f)*(1-f));
        }
    }
    static int fillEnd(int left, int right, float progress) { return left + (int) Math.floor(Math.max(0, right - left) * unit(progress)); }
    private static float unit(float value) { return Float.isFinite(value) ? Math.clamp(value, 0F, 1F) : 0; }

    /** No Minecraft dependencies in the state machine; all events use raw synchronized samples. */
    static final class State {
        // Persistent slots for sovereign embers and armor fragments.
        static final int PARTICLE_LIMIT = 14;
        final int seed;
        final double offset;
        int entityId;
        float health, armor, rageProgress, damageStrength, impactStrength, rebirthFrom, rebirthTo;
        boolean initialized, ritual, rage, death, rageSeen, deathSeen;
        double time, lastSeen, previousTime, nextEmber;
        double damageAt = -100, impactAt = -100, shatterAt = -100, rebirthAt = -100, rageAt = -100, deathAt = -100;
        final float[] px = new float[PARTICLE_LIMIT], py = new float[PARTICLE_LIMIT];
        final float[] vx = new float[PARTICLE_LIMIT], vy = new float[PARTICLE_LIMIT];
        final double[] born = new double[PARTICLE_LIMIT], life = new double[PARTICLE_LIMIT];
        final boolean[] shard = new boolean[PARTICLE_LIMIT];
        int sequence;

        State(UUID id, int entityId) {
            this.entityId = entityId;
            seed = id.hashCode(); offset = (seed & 1023) / 1024.0;
        }

        void observe(float hp, float shield, boolean ritual, boolean rage, boolean death, float rageProgress, double now) {
            if (!Double.isFinite(now)) return;
            time = Math.max(time, now);
            hp = unit(hp); shield = unit(shield); rage &= !death;
            if (!initialized) {
                initialized = true; previousTime = time; nextEmber = time;
                rageSeen = rage; deathSeen = death;
            } else {
                boolean combat = !ritual && !death && !this.ritual && !this.death && this.rage == rage;
                float loss = health - hp, armorLoss = armor - shield;
                if (combat && loss > .000001F) {
                    damageAt = time; damageStrength = Math.clamp((float) Math.sqrt(loss) * 3, .08F, 1F);
                }
                if (combat && armorLoss > .000001F) {
                    impactAt = time; impactStrength = Math.clamp(armorLoss * 7, .15F, 1F);
                    if (armor > 0 && shield == 0) {
                        shatterAt = time;
                        for (int i = 0; i < 8; i++) spawn(true, time);
                    }
                }
                if (!ritual && !death && shield > armor + .000001F) {
                    // Extend an in-flight sweep instead of restarting it for every regen packet.
                    if (time - rebirthAt >= .28) { rebirthAt = time; rebirthFrom = armor; }
                    rebirthTo = shield;
                }
                if (rage && !rageSeen) {
                    rageSeen = true; rageAt = time;
                    for (int i = 0; i < 6; i++) spawn(false, time);
                }
                if (death && rageSeen && !deathSeen) { deathAt = time; deathSeen = true; }
            }
            if (death) {
                java.util.Arrays.fill(life, 0);
                damageAt = impactAt = shatterAt = rebirthAt = rageAt = -100;
            }
            this.health = hp; this.armor = shield; this.ritual = ritual;
            this.rage = rage; this.death = death; this.rageProgress = unit(rageProgress); lastSeen = time;
        }

        void advance(double now) {
            if (!initialized || !Double.isFinite(now)) return;
            time = Math.max(time, now);
            double dt = time - previousTime;
            previousTime = time;
            for (int i = 0; i < PARTICLE_LIMIT; i++) if (life[i] > 0) {
                if (time - born[i] >= life[i]) { life[i] = 0; continue; }
                float lived = (float) Math.min(dt, Math.max(0, time - born[i]));
                px[i] += vx[i] * lived; py[i] += vy[i] * lived;
            }
            if (!death && time >= nextEmber) {
                spawn(false, time); // No backlog after a hidden HUD or stalled frame.
                nextEmber = time + (rage ? .14 - .06 * rageProgress : ritual ? .35 : .65);
            }
        }

        private void spawn(boolean broken, double now) {
            for (int i = 0; i < PARTICLE_LIMIT; i++) if (life[i] <= 0 || now - born[i] >= life[i]) {
                int random = mix(seed + ++sequence * 313);
                shard[i] = broken; born[i] = now; life[i] = broken ? .8 : .8 + ((random >>> 8) & 7) * .07;
                px[i] = broken ? 0 : ((random >>> 4) & 1023) / 1023F;
                py[i] = 0;
                vx[i] = broken ? ((random & 15) - 7) * 1.7F : ((random & 7) - 3) * .004F;
                vy[i] = broken ? 2 + ((random >>> 16) & 7) : -2 - ((random >>> 16) & 3);
                return;
            }
        }

        float intensity() { return death ? 0 : rage ? 1 : !ritual && health < .30F ? .65F : .25F; }
        float envelope(double start, double duration) {
            double age = (time - start) / duration;
            return age < 0 || age >= 1 ? 0 : (float) (Math.sin(Math.PI * Math.min(1, age * 5) / 2) * (1 - age) * (1 - age));
        }
        int particleCount() { int count = 0; for (double duration : life) if (duration > 0) count++; return count; }
    }

    static final class Registry {
        final Map<UUID, State> entries = new HashMap<>();
        private Object world;
        void world(Object next) { if (next != world) { entries.clear(); world = next; } }
        State get(UUID id, int entityId) {
            State state = entries.get(id);
            if (state == null) { state = new State(id, entityId); entries.put(id, state); }
            state.entityId = entityId;
            return state;
        }
    }
}
