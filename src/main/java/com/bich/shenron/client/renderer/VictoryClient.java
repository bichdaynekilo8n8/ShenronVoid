package com.bich.shenron.client.renderer;

import com.bich.shenron.item.SkyfractureRelicItem;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.UUID;
import static com.bich.shenron.world.fracture.FractureTimeline.*;

public final class VictoryClient {
    private static final ArrayList<Voice> VOICES=new ArrayList<>(12);
    private static ClientLevel world;
    private static long last=-1, retry, portal=-1, lateClaim=-1;
    private static int time=-1, prior=-1, heartSlot=-1;
    private static long portalMillis;
    private static volatile float environment=1, other=1;
    private VictoryClient() {}

    public static float volume(SoundSource category) {
        if(category==SoundSource.MUSIC || category==SoundSource.AMBIENT || category==SoundSource.WEATHER
                || category==SoundSource.NEUTRAL) return environment;
        return other;
    }

    private static void mix(Minecraft mc,float ambient,float rest) {
        if(environment==ambient && other==rest) return;
        environment=ambient; other=rest;
        // SoundEngine refreshes live source gains. Never write sliders or modify master gain.
        mc.getSoundManager().updateSourceVolume(SoundSource.MUSIC,mc.options.getSoundSourceVolume(SoundSource.MUSIC));
    }

    static void reset(Minecraft mc) {
        for(var v:VOICES) mc.getSoundManager().stop(v);
        VOICES.clear();
        mix(mc,1,1);
        time=prior=heartSlot=-1; world=null; last=portal=lateClaim=-1; retry=0;
    }

    static boolean omen() {
        return world!=null && world.dimension()==Level.OVERWORLD && time>=STILL && time<RETURN_END
                && CovenantClientConfig.REALITY_EFFECTS.get();
    }
    static float cooling() {return !omen()?0:(float)(smooth(time,400,700)*(1-smooth(time,1640,1800)));}
    static float eclipse() {return omen() ? (float)FractureTimeline.eclipse(time) : 0;}
    static boolean crossing() {
        return world != null && portal >= 0 && net.minecraft.Util.getMillis() - portalMillis < 850;
    }

    public static void portalHeart(net.minecraft.client.gui.GuiGraphics gui) {
        if (!crossing() || !CovenantClientConfig.REALITY_EFFECTS.get()) return;
        var player = Minecraft.getInstance().player;
        if (player == null || heartSlot < 0) return;
        var heart = player.getInventory().getItem(heartSlot);
        if (!SkyfractureRelicItem.veiled(heart)) return;
        double t = net.minecraft.Util.getMillis() - portalMillis;
        float size = (float) (1.5 * smooth(t, 0, 130) * (1 - smooth(t, 520, 850)));
        if (size < .02f) return;
        var pose = gui.pose();
        pose.pushPose();
        try {
            pose.translate(gui.guiWidth() * .5f, gui.guiHeight() * .78f, 0);
            pose.scale(size, size, size);
            gui.renderItem(heart, -8, -8);
        } finally {
            pose.popPose();
        }
    }
    static double glow(float partial) {
        if (!CovenantClientConfig.REALITY_EFFECTS.get()) return 0;
        boolean subdued=CovenantClientConfig.REALITY_REDUCED_FLASH.get();
        if (crossing()) return subdued ? .24 : 1;
        return omen() ? cooling()*.48+heartbeat(time+partial)*(subdued ? .42 : 1.85) : 0;
    }

    private static final class Voice extends AbstractSoundInstance {
        Voice(String cue, Vec3 p,double gain,double speed, SoundSource source) {
            super(SoundEvent.createVariableRangeEvent(GuardianModels.id("fracture_"+cue)),source,RandomSource.create());
            volume=(float)(gain*CovenantClientConfig.REALITY_VOLUME.get());
            pitch=(float)speed;
            if(p==null){relative=true;attenuation=Attenuation.NONE;}
            else {x=p.x;y=p.y;z=p.z;}
        }
    }

    static void play(String cue, Vec3 at,double gain,double pitch) {
        if(VOICES.size()>=14 || CovenantClientConfig.REALITY_VOLUME.get()<=0) return;
        var sound=new Voice(cue,at,gain,pitch,at==null?SoundSource.PLAYERS:SoundSource.HOSTILE);
        Minecraft.getInstance().getSoundManager().play(sound);
        VOICES.add(sound);
    }

    // A read-only subtitle layer supports late joins and GUI scale changes without owning vanilla titles.
    static void captions(net.neoforged.neoforge.client.event.RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (world == null || world != mc.level || mc.options.hideGui || mc.screen != null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double t = time + partial;
        if (world.dimension() == Level.END || lateClaim >= 0) {
            boolean claim = t >= CLAIM || lateClaim >= 0;
            double local = lateClaim >= 0 ? world.getGameTime() - lateClaim + partial : t - (claim ? CLAIM : VICTORY);
            double alpha = smooth(local, 0, claim ? 10 : 8) * (1 - smooth(local, claim ? 122 : 74, claim ? 142 : 90));
            if (alpha >= .025) {
                var gui = event.getGuiGraphics();
                String key = claim ? "claim" : "victory";
                caption(gui, mc, key + ".title", 2.8f, -.064, alpha, 0xfff6e5);
                caption(gui, mc, key + ".subtitle", 1.4f, .075, alpha, 0xe5e1ff);
            }
            return;
        }
        if (world.dimension() != Level.OVERWORLD || time < CLOSE || time >= RETURN_END) return;
        int start=t<1680 ? CLOSE : t<TRUTH ? 1680 : TRUTH;
        double end=start==TRUTH ? RETURN_END : start+40;
        double a=smooth(t,start,start+5)*(1-smooth(t,end-7,end));
        if(a<.025) return;
        var gui=event.getGuiGraphics();
        caption(gui,mc,start==CLOSE ? "fall" : start==1680 ? "seal" : "truth.title",
                start==TRUTH ? 2.8f : 1.75f, start==TRUTH ? -.054 : 0, a, 0xeee8ff);
        if(start==TRUTH) caption(gui,mc,"truth.subtitle",1.35f,.075,a,0xd8c3e9);
    }

    private static void caption(net.minecraft.client.gui.GuiGraphics gui,Minecraft mc,String key,float scale,
                                double lift,double alpha,int tint) {
        var text=Component.translatable("cinematic.shenronvoid.fracture."+key);
        int width=mc.font.width(text);
        scale=Math.min(scale,.91f*gui.guiWidth()/Math.max(1,width));
        var p=gui.pose();
        p.pushPose();
        try {
            p.translate(gui.guiWidth()*.5,gui.guiHeight()*(.5+lift),0);
            p.scale(scale,scale,1);
            gui.drawString(mc.font,text,-width/2,-mc.font.lineHeight/2,((int)(255*alpha)<<24)|tint,true);
        } finally {p.popPose();}
    }

    private static boolean cue(int tick) { return crossed(prior,time,tick); }

    public static void enteredPortal() {
        var player=Minecraft.getInstance().player;
        if(player==null || world==null || world.dimension()!=Level.END || portal>=0) return;
        var inv=player.getInventory();
        for(int i=0;i<inv.getContainerSize();i++) {
            if(SkyfractureRelicItem.veiled(inv.getItem(i))) {
                heartSlot = i;
                portalMillis = net.minecraft.Util.getMillis();
                portal=world.getGameTime();
                if (CovenantClientConfig.REALITY_EFFECTS.get()) play("heart",null,.14,.91);
                return;
            }
        }
    }

    static void tick(Minecraft mc) {
        if(mc.level!=world) { reset(mc); world=mc.level; }
        if(world==null || mc.player==null || mc.isPaused()) return;
        long now=world.getGameTime();
        if(now==last) return;
        last=now;
        VOICES.removeIf(v->!mc.getSoundManager().isActive(v));
        boolean end=world.dimension()==Level.END;
        if (mc.screen == null && mc.player.isAlive() && now >= retry && world.hasChunkAt(mc.player.blockPosition())) {
            if (end && portal < 0) {
                var pos = mc.player.blockPosition();
                if (world.getBlockState(pos).is(Blocks.END_PORTAL) || world.getBlockState(pos.below()).is(Blocks.END_PORTAL))
                    enteredPortal();
            } else if (world.dimension() == Level.OVERWORLD && time < 0) {
                retry=now+40;
                var inv=mc.player.getInventory();
                for(int i=0;i<inv.getContainerSize();i++) {
                    var stack=inv.getItem(i);
                    if(!SkyfractureRelicItem.veiled(stack)) continue;
                    UUID id=stack.get(RelicComponents.ID.get());
                    if(id==null) continue;
                    PacketDistributor.sendToServer(new FalseVictory.Ready(id));
                    retry=now+80;
                    break;
                }
            }
        }
        int next=-1;
        if(end) {
            var received=FracturePacket.clientScene(world);
            if(received!=null) next=(int)received.age(now,0);
            if(next>=END) next=-1;
        } else if(world.dimension()==Level.OVERWORLD) {
            for(var a:FracturePacket.clientEffects(world)) if(a.effect().kind()==FracturePacket.Kind.RETURN)
                next=(int)a.age(now,0);
        }
        if (lateClaim >= 0 && now - lateClaim >= 142) lateClaim = -1;
        if (next < 0 && lateClaim < 0) {
            for (var active : FracturePacket.clientEffects(world)) {
                if (active.effect().kind() == FracturePacket.Kind.CLAIM
                        && active.effect().actorId() == mc.player.getId() && active.age(now, 0) <= 1) {
                    lateClaim = now;
                    break;
                }
            }
        }
        prior=time;time=next;
        if(time<0 || !CovenantClientConfig.REALITY_EFFECTS.get()){
            mix(mc,1,1);
            if (!CovenantClientConfig.REALITY_EFFECTS.get() && !VOICES.isEmpty()) {
                for(var sound:VOICES) mc.getSoundManager().stop(sound);
                VOICES.clear();
            }
            return;
        }
        if(prior<0) prior=time<=4?-1:time-1;
        if(time<=prior) { time=prior; return; }
        Vec3 at=mc.player.getEyePosition();
        if(end) {
            if(cue(0)) play("laurel",null,.81,1);
            return;
        }
        mix(mc,(float)Math.max(.0001,FractureTimeline.mix(time,true)),(float)Math.max(.0001,FractureTimeline.mix(time,false)));
        if(cue(706))play("heart",null,.33,.8);
        if(cue(805))play("heart",null,.58,.91);
        if(cue(899))play("heart",null,.84,1);
        if(cue(BREACH - 6))play("split",at.add(-9,6,4),.46,.66);
        if(cue(ECLIPSE))play("weight",null,.54,1);
        if(cue(BREACH)) {
            play("split",at.add(0,4,-2),1,1);
            if (!CovenantClientConfig.REALITY_REDUCED_FLASH.get() && world.canSeeSky(mc.player.blockPosition()))
                CombatBursts.play(CombatBursts.Cue.RIFT_LEAK,world,BREACH,at.add(0,6,0),new Vec3(0,-1,0));
        }
        if(cue(ROAR))play("other_side",at.add(0,6,0),1.13,.96);
        if(cue(ROAR + 2))play("rupture",at.add(4,4,0),.76,.74);
    }
}
