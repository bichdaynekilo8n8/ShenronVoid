package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.ShenronSovereignDeathRenderer;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.entity.ShenronDeathCinematic;
import com.bich.shenron.registry.ModSounds;
import com.bich.shenron.world.altar.ShenronMusicPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.UUID;

import static com.bich.shenron.entity.ShenronDeathCinematic.*;

/** Envelopes existing server cues, including their sample tails. Never replays missed cues. */
@EventBusSubscriber(modid=ShenronMod.MODID,value=Dist.CLIENT)
public final class ShenronDeathAudio {
    private static ClientLevel sceneLevel;
    private static UUID actor;
    private static int previous;
    private static boolean bedStarted, victoryStarted;
    private record Cue(int tick, java.util.function.Supplier<SoundEvent> sound, float volume, float pitch) {}
    private static final Cue[] CUES = {
            new Cue(0, ModSounds.SOVEREIGN_FRACTURE, .45F, .68F),
            new Cue(23, ModSounds.SOVEREIGN_HEARTBEAT, .66F, .74F),
            new Cue(55, ModSounds.SOVEREIGN_HEARTBEAT, .48F, .67F),
            new Cue(91, ModSounds.SOVEREIGN_HEARTBEAT, .35F, .66F),
            new Cue(132, () -> SoundEvents.LIGHTNING_BOLT_THUNDER, .16F, .62F),
            new Cue(190, ModSounds.SOVEREIGN_ARMOR_LOCK, .34F, .74F),
            new Cue(235, ModSounds.SOVEREIGN_CHARGE, .38F, .72F),
            new Cue(291, ModSounds.SOVEREIGN_RELEASE, .32F, .83F),
            new Cue(318, ModSounds.SOVEREIGN_REBIRTH, .36F, .72F),
            new Cue(471, ModSounds.SOVEREIGN_HEARTBEAT, .53F, .81F),
            new Cue(518, ModSounds.SOVEREIGN_FRACTURE, .38F, .77F),
            new Cue(LAST_HEARTBEAT, ModSounds.SOVEREIGN_HEARTBEAT, .52F, .64F),
            new Cue(RELEASE, ModSounds.SOVEREIGN_RELEASE, .66F, .82F)
    };
    private ShenronDeathAudio() { }
    @SubscribeEvent public static void cue(PlaySoundEvent event){
        SoundInstance sound=event.getSound();
        var mc=Minecraft.getInstance();
        if(sound==null||sound instanceof DyingCue||sound instanceof TimelineSound||mc.level==null
                ||!sound.getLocation().getNamespace().equals(ShenronMod.MODID)
                ||!sound.getLocation().getPath().startsWith("sovereign_"))return;
        Vec3 origin=new Vec3(sound.getX(),sound.getY(),sound.getZ());
        var boss=mc.level.getEntitiesOfClass(ShenronBossEntity.class,new AABB(origin,origin).inflate(4),
                ShenronSovereignDeathRenderer::active).stream()
                .min(java.util.Comparator.comparingDouble(b->b.distanceToSqr(origin))).orElse(null);
        if(boss!=null)event.setSound(new DyingCue(sound,boss));
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        var scene = ShenronMusicPacket.lastCovenant(mc.level);
        if (scene != null && mc.player != null && audible(scene, mc.player.position(), mc.level.getGameTime())) {
            var id = scene.packet().bossId();
            int age = scene.ticks(mc.level.getGameTime());
            if (sceneLevel != mc.level || !id.equals(actor)) {
                sceneLevel = mc.level;
                actor = id;
                previous = age <= 2 ? -1 : age;
                bedStarted = victoryStarted = false;
                mc.getMusicManager().stopPlaying();
            }
            // A replacement or reconnect starts a softly faded bed at the current beat
            // window. Missed one-shots are never queued and no codec seek is required.
            if (!bedStarted && age >= TREMBLE && age < SILENCE) {
                bedStarted = true;
                play(mc, ModSounds.SUMMONING_MUSIC.get(), .60F, .74F, age, 0);
            }
            if (!victoryStarted && age >= DISSOLVE + 8 && age < END - 16) {
                victoryStarted = true;
                play(mc, ModSounds.SHENRON_ENDING_MUSIC.get(), .34F, .88F, age, 2);
            }
            for (Cue cue : CUES) {
                if (previous < cue.tick && age >= cue.tick && age - cue.tick <= 2)
                    play(mc, cue.sound.get(), cue.volume, cue.pitch, age,
                            cue.tick == LAST_HEARTBEAT ? 3 : cue.tick >= RELEASE ? 2 : 1);
            }
            if (age % 20 == 0) mc.getMusicManager().stopPlaying();
            previous = Math.max(previous, age);
            return;
        }
        if (sceneLevel != null) reset();
        if(mc.level==null||mc.player==null)return;
        if(!mc.level.getEntitiesOfClass(ShenronBossEntity.class,mc.player.getBoundingBox().inflate(96),
                b->ShenronSovereignDeathRenderer.active(b)&&!b.isLastCovenant()
                        &&(!b.isDeathCinematic()||b.getDeathCinematicTicks()<440)).isEmpty())
            mc.getMusicManager().stopPlaying();
    }

    private static boolean audible(ShenronMusicPacket.Received received, Vec3 listener, long time) {
        var scene = received.packet().deathScene();
        return listener.distanceToSqr(scene.origin()) < 112 * 112
                || scene.departure() != null && received.ticks(time) < RECALL_ARRIVE + 8
                && listener.distanceToSqr(scene.departure()) < 100 * 100;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    private static void reset() {
        sceneLevel = null;
        actor = null;
        bedStarted = victoryStarted = false;
    }

    private static void play(Minecraft mc, SoundEvent event, float gain, float pitch, int start, int band) {
        var entry = mc.getSoundManager().getSoundEvent(event.getLocation());
        if (entry != null && entry.getWeight() > 0)
            mc.getSoundManager().play(new TimelineSound(event, sceneLevel, actor, gain, pitch, start, band));
    }

    private static final class TimelineSound extends AbstractTickableSoundInstance {
        private final ClientLevel level;
        private final UUID owner;
        private final float gain;
        private final int start, band;

        TimelineSound(SoundEvent event, ClientLevel level, UUID owner, float gain, float pitch, int start, int band) {
            super(event, band == 1 || band == 3 ? SoundSource.HOSTILE : SoundSource.RECORDS, RandomSource.create());
            this.level = level;
            this.owner = owner;
            this.gain = gain;
            this.pitch = pitch;
            this.start = start;
            this.band = band;
            this.volume = band == 0 ? 0 : gain;
            this.relative = true;
            this.attenuation = Attenuation.NONE;
        }

        @Override public boolean canStartSilent() { return true; }

        @Override public void tick() {
            var mc = Minecraft.getInstance();
            var scene = ShenronMusicPacket.lastCovenant(level);
            if (mc.level != level || mc.player == null || scene == null || !owner.equals(scene.packet().bossId())
                    || !audible(scene, mc.player.position(), level.getGameTime())) {
                stop();
                return;
            }
            int tick = scene.ticks(level.getGameTime());
            if (band != 2 && tick >= RELEASE || tick >= END) {
                stop();
                return;
            }
            if (band == 0) {
                float rise = .30F + .70F * smooth(tick, FAREWELL, SILENCE);
                volume = gain * rise * smooth(tick, start, start + 24);
            } else {
                volume = gain;
                if (start >= DISSOLVE) volume *= smooth(tick, start, start + 14) * (1 - smooth(tick, END - 24, END));
            }
            if (band < 2) volume *= 1 - smooth(tick, SILENCE, LAST_HEARTBEAT - 3);
            if (band == 3) volume *= 1 - smooth(tick, RELEASE - 5, RELEASE);
        }
    }
    static final class DyingCue extends AbstractTickableSoundInstance {
        private final SoundInstance original;
        private final ShenronBossEntity boss;
        private final boolean charge;
        private int awaitHandoff;
        DyingCue(SoundInstance original,ShenronBossEntity boss){
            super(SoundEvent.createVariableRangeEvent(original.getLocation()),original.getSource(),RandomSource.create());
            this.boss=boss;
            this.original=original;
            // The release packet can precede this tick's synchronized state metadata.
            charge=boss!=null&&boss.isDeathCharging()&&!original.getLocation().getPath().equals("sovereign_release");
            // PlaySoundEvent runs BEFORE SoundEngine resolves the sample. Neither
            // getVolume() nor getPitch() is safe here on AbstractSoundInstance.
            x=original.getX();y=original.getY();z=original.getZ();
            attenuation=original.getAttenuation();relative=original.isRelative();
            looping=original.isLooping();delay=original.getDelay();
        }
        @Override public net.minecraft.client.sounds.WeighedSoundEvents resolve(net.minecraft.client.sounds.SoundManager manager){
            var resolved=original.resolve(manager);
            sound=original.getSound();
            return resolved;
        }
        @Override public float getVolume(){return original.getVolume()*volume;}
        @Override public float getPitch(){return original.getPitch();}
        @Override public boolean canPlaySound(){return original.canPlaySound();}
        @Override public boolean canStartSilent(){return original.canStartSilent();}
        @Override public void tick(){
            if(!charge&&boss.isDeathCharging()&&++awaitHandoff<=4)return;
            if(boss.isRemoved()||boss.level()!=Minecraft.getInstance().level
                    ||charge!=boss.isDeathCharging()||!ShenronSovereignDeathRenderer.active(boss)){stop();return;}
            int t=charge?boss.getDeathChargeTicks():boss.getDeathCinematicTicks();
            int end=charge?190:350;
            volume=Math.clamp((end-t)/8F,0,1);
            if(t>=end)stop();
        }
    }
}
