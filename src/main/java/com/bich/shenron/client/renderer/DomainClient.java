package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.CombatBursts.Cue;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.SovereignDomain;
import com.bich.shenron.world.fracture.DomainTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import com.bich.shenron.world.fracture.DomainSignal;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DomainClient {
    private static ClientLevel level;
    private static SovereignDomain current;
    private static int entered;
    private static long last;
    private static ItemStack relic = ItemStack.EMPTY;
    private static Vec3 absorption;
    private static LivingEntity caster;
    private static LivingEntity localPlayer;
    private static ItemStack visibleRelic = ItemStack.EMPTY;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private DomainClient() {}

    record View(SovereignDomain field, double age, double collapse, double intensity, double entry) {
        RelicEnergy kind() { return field.energy(); }
        boolean ending() { return field.state() == DomainTimeline.State.COLLAPSING; }
        double power() { return .66 + .17 * (field.phase() - 1); }
        double beat() { return age * field.canonicalTicks() / field.expansionTicks(); }
        double reveal() {
            return switch (kind()) {
                case ABYSSAL -> smooth(beat(), 40, 180);
                case DESTRUCTION -> smooth(beat(), 60, 205);
                case ETERNITY -> smooth(beat(), 160, 260);
            };
        }
        double fade() { return 1 - smooth(collapse, .28, 1); }
        double pulse() {
            return CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? 0 :
                    .5 + .5 * Math.sin(age * (.064 + field.phase() * .022));
        }
    }

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path); }
    static int quality() { return CinematicMaterials.reduced() ? 0 : CovenantClientConfig.DOMAIN_QUALITY.get().ordinal(); }
    static boolean visuals() { return CovenantClientConfig.REALITY_EFFECTS.get() && !ShaderPackState.shadowPass(); }
    static Vec3 absorption() { return absorption; }
    static LivingEntity caster() { return caster == null || caster.isRemoved() ? null : caster; }

    static View view(double partial) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var d = current;
        if (d == null || player == null || mc.level != level || player.isSpectator() || !player.isAlive()
                || !d.contains(player.getX(), player.getZ())) return null;
        double entry = player.tickCount - entered + partial;
        double distance = Math.hypot(player.getX() - d.center().x, player.getZ() - d.center().z);
        double edge = smooth(d.radius() - distance, 0, Math.min(6, d.radius() * .16));
        double age = d.age(player,partial);
        if (age < 0) return null;
        if (d.state() == DomainTimeline.State.ACTIVE) age = Math.max(age, d.expansionTicks());
        double collapse = d.state() == DomainTimeline.State.COLLAPSING
                ? Math.clamp((level.getGameTime() - d.since() + partial) / d.collapseTicks(), 0, 1) : 0;
        if (collapse >= 1) return null;
        double intensity = edge * smooth(entry, 0, 10) * (1 - smooth(collapse, .5, 1));
        return new View(d, age, collapse, intensity, entry);
    }

    public static double expansionAge(LivingEntity boss, float partial) {
        if (current == null || !boss.isAlive() || !boss.getUUID().equals(current.owner())
                || current.state() != DomainTimeline.State.FORMING || !visuals()) return -1;
        var v = view(partial);
        if (v == null) return -1;
        caster = boss;
        return v.beat();
    }

    private static ItemStack carried(Minecraft mc) {
        var inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); ++i) {
            var item = inventory.getItem(i);
            if (RealityFracture.isRelic(item) && item.has(RelicComponents.ID.get()) && item.has(RelicComponents.SEAL.get()))
                return item;
        }
        return ItemStack.EMPTY;
    }

    static int resonance(ItemStack stack, float partial) {
        if (current == null || !visuals()) return 0;
        if ((relic.isEmpty() || !ItemStack.isSameItemSameComponents(stack, relic))
                && (visibleRelic.isEmpty() || !ItemStack.isSameItemSameComponents(stack, visibleRelic))) return 0;
        var v = view(partial);
        if (v == null) return 0;
        int alpha = (int)(v.intensity() * (135 + 64 * v.pulse() + (absorption == null ? 0 : 44)));
        return alpha == 0 ? 0 : alpha << 24 | v.kind().color();
    }

    private static Cue cue(RelicEnergy type) {
        return switch (type) {
            case ABYSSAL -> Cue.DOMAIN_SOUL;
            case DESTRUCTION -> Cue.DOMAIN_ASH;
            case ETERNITY -> Cue.DOMAIN_VOID;
        };
    }

    private static final Vec3[] muzzles=new Vec3[3];
    static Vec3 muzzle(int slot,Vec3 fallback) { return muzzles[slot]==null?fallback:muzzles[slot]; }
    public static boolean introducing(LivingEntity boss) {
        return current!=null && current.energy().closed() && current.owner().equals(boss.getUUID())
                && (current.state()==DomainTimeline.State.FORMING || current.state()==DomainTimeline.State.REVEALING
                && boss.level().getGameTime()-current.since()<30);
    }
    private static boolean stunned() {
        var v=view(0);
        return v!=null && v.kind().closed() && v.field().state()==DomainTimeline.State.FORMING
                && v.age()>=v.field().expansionTicks()-18;
    }
    @SubscribeEvent public static void lock(net.neoforged.neoforge.client.event.MovementInputUpdateEvent event) {
        if(!stunned()) return;
        var input=event.getInput();
        input.forwardImpulse=input.leftImpulse=0;
        input.up=input.down=input.left=input.right=input.jumping=false;
    }
    @SubscribeEvent public static void action(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        if(stunned()) { event.setSwingHand(false); event.setCanceled(true); }
    }

    static void head(LivingEntity boss, int socket, Vec3 at, float partial) {
        double age = expansionAge(boss, partial);
        if(age>=0 && CinematicRenderPipeline.mainView()) muzzles[socket]=at;
        if ((age < 96 || age > 102) && (age < 237 || age > 244) || !CinematicRenderPipeline.mainView()) return;
        CombatBursts.play(Cue.DOMAIN_ASH, current.owner(), current.opened() - 1 - socket - (age > 200 ? 4 : 0),
                at, boss.getLookAngle().add(0, .28, 0));
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != level) {
            reset();
            level = mc.level;
        }
        if (level == null || mc.isPaused()) return;
        var player = mc.player;
        var next = player == null || !player.isAlive() || player.isSpectator() ? null : SovereignDomain.clientAt(player);
        long now = level.getGameTime();
        if (next == null || current == null || player != localPlayer
                || !next.id().equals(current.id()) || next.opened() != current.opened()) {
            if (current != null) reset();
            if (next == null) return;
            localPlayer = player;
            entered = player.tickCount;
            last = now - 1;
        }
        boolean shifted = current != null && next.phase() != current.phase();
        current = next;
        if (shifted) DomainAudio.phase(next.phase());
        if (next.state() != DomainTimeline.State.FORMING) caster = null;
        var v = view(0);
        if (v == null) return;
        boolean hadRelic = !relic.isEmpty();
        if (v.entry() == 0 || now % 5 == 0 || !relic.isEmpty() && !RealityFracture.isRelic(relic))
            relic = carried(mc);
        absorption = null;
        if (v.ending()) {
            for (var active : FracturePacket.clientEffects(level)) {
                var fx = active.effect();
                if (fx.kind() == FracturePacket.Kind.ABSORPTION && fx.energy() == v.kind()
                        && fx.started() >= next.opened() && fx.destination() != null) {
                    absorption = RelicCinematics.absorptionAt(level,active);
                    break;
                }
            }
        }
        // Other clients already receive the held item and its synchronized relic components.
        if (now % 10 == 0 || v.entry() == 0) {
            visibleRelic = ItemStack.EMPTY;
            if (relic.isEmpty() && visuals()) {
                for (var observer : level.players()) {
                    if (observer == player || !observer.isAlive() || observer.isSpectator()
                            || !next.contains(observer.getX(), observer.getZ())) continue;
                    var held = observer.getMainHandItem();
                    if (!RealityFracture.isRelic(held)) held = observer.getOffhandItem();
                    if (!RealityFracture.isRelic(held) || !held.has(RelicComponents.ID.get())
                            || !held.has(RelicComponents.SEAL.get())) continue;
                    visibleRelic = held;
                    if (observer.distanceToSqr(player) < 40 * 40)
                        CombatBursts.play(cue(v.kind()), next.owner(), Long.MIN_VALUE / 2 + now,
                                observer.position().add(0, 1, 0).add(observer.getLookAngle().scale(.52)), UP);
                    break;
                }
            }
        }
        boolean resonance = !relic.isEmpty() && !hadRelic && next.live();
        DomainAudio.tick(v, last, now, resonance);
        if (last != now) {
            var signal = next.signal(player);
            if (signal != null && visuals()) warning(v, signal, player, now);
            if (visuals() && v.kind() == RelicEnergy.ETERNITY) stars(v, player, now);
        }
        if (visuals() && v.intensity() > .01) {
            DomainScene.tick(level, v, player.position(), now);
            int interval = Math.max(4, 19 - 2 * quality() - 3 * next.phase());
            if (now != last && now % interval == 0) {
                var random = net.minecraft.util.RandomSource.create(now ^ next.owner().getLeastSignificantBits());
                Vec3 offset = new Vec3(random.nextDouble() * 14 - 7, v.kind() == RelicEnergy.DESTRUCTION ? 5 : .1,
                        random.nextDouble() * 14 - 7);
                Vec3 at = player.position().add(offset);
                if (next.contains(at.x, at.z))
                    CombatBursts.play(cue(v.kind()), next.owner(), now, at, switch (v.kind()) {
                        case ABYSSAL -> UP;
                        case DESTRUCTION -> new Vec3(.3, -1, .18);
                        case ETERNITY -> next.center().add(0, 65, 0).subtract(at);
                    });
            }
            if (!relic.isEmpty() && (resonance || now % (absorption == null ? 21 : 9) == 0)) {
                boolean left = (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT)
                        ^ RealityFracture.isRelic(player.getOffhandItem());
                var hand = player.getEyePosition().add(player.getLookAngle().scale(.84))
                        .add(player.getLookAngle().cross(UP).normalize().scale(left ? -.41 : .41)).add(0, -.38, 0);
                CombatBursts.play(cue(v.kind()), next.owner(), Long.MIN_VALUE + now, hand,
                        absorption == null ? UP : absorption.subtract(hand));
            }
        }
        last = now;
    }

    private static void warning(View v, DomainSignal signal, LivingEntity player, long now) {
        double elapsed = now - signal.start() - signal.delay();
        if (elapsed >= signal.lifetime()) return;
        int samples = Math.min(v.field().samples(player), 9 + 5 * quality());
        if (signal.count() > 1) samples = Math.max(6, samples / 2);
        double radius = signal.radius(elapsed);
        if (!signal.wave() && now % 3 != 0 && elapsed != 0) return;
        var particle = switch (v.kind()) {
            case ABYSSAL -> com.bich.shenron.world.fracture.abyssal.WRParticles.SOUL_WISP.get();
            case DESTRUCTION -> ParticleTypes.FLAME;
            case ETERNITY -> ParticleTypes.END_ROD;
        };
        for (int k = 0; k < signal.count(); k++) {
            Vec3 at = signal.point(k);
            if (at.distanceToSqr(player.position()) > (radius + 66) * (radius + 66)) continue;
            for (int i = 0; i < samples; i++) {
                double a = Math.TAU * i / samples + now * .073;
                double x = at.x + radius * Math.cos(a), z = at.z + radius * Math.sin(a);
                if (!v.field().contains(x, z)) continue;
                level.addParticle(particle, x, at.y + .16, z, 0, elapsed < 0 ? .011 : .08, 0);
            }
            if (signal.kind() == DomainSignal.Kind.STORM || signal.kind() == DomainSignal.Kind.COLLAPSE) {
                double h = Math.max(.2, -elapsed * .48);
                for (int j = 0; j < 6; j++)
                    level.addParticle(particle, at.x, at.y + h + j * .65, at.z, 0, -.18, 0);
            }
            if (signal.crystal()) level.addParticle(v.kind() == RelicEnergy.ABYSSAL ? particle : ParticleTypes.REVERSE_PORTAL,
                    at.x,at.y+1,at.z,0,.09,0);
        }
    }

    private static void stars(View view, LivingEntity player, long now) {
        var field = view.field();
        double beat = view.beat();
        double edge = field.radius() - player.position().subtract(field.center()).horizontalDistance();
        if (edge < 20 || beat < 80) {
            for (int i = 0; i <= quality(); i++) {
                double a = i * 2.4 + now * .16;
                level.addParticle(ParticleTypes.REVERSE_PORTAL, player.getX() + 3 * Math.cos(a), player.getY() + 1.7,
                        player.getZ() + 3 * Math.sin(a), .13 * Math.sin(a), .055, -.13 * Math.cos(a));
            }
        }
        if (beat < 160 || view.ending()) return;
        int count = 2 + quality() * 2;
        for (int i = 0; i < count; i++) {
            double a = i * Math.TAU / count + now * .031;
            double r = 18 + 2 * Math.sin(a * 3 + now * .05);
            var star = field.center().add(Math.cos(a) * r, 88 + 6 * Math.sin(a), Math.sin(a) * r);
            if (star.distanceToSqr(player.position()) < 160 * 160)
                level.addParticle(ParticleTypes.END_ROD, star.x, star.y, star.z, -.085 * Math.sin(a), .01, .085 * Math.cos(a));
        }
        if (beat > 236 && beat < 355 && caster() != null) {
            var dragon = caster();
            var dir = dragon.getLookAngle().multiply(1, 0, 1).normalize();
            var point = dragon.position().add(dir.scale((310 - beat) * .7)).add(0, 3, 0);
            for (int i = 0; i < count * 3; i++) {
                double a = now * .14 + Math.TAU * i / (count * 3);
                var pos = point.add(-dir.z * 13 * Math.cos(a), 13 * Math.sin(a), dir.x * 13 * Math.cos(a));
                level.addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0, 0, 0);
            }
        }
    }

    @SubscribeEvent public static void shake(ViewportEvent.ComputeCameraAngles event) {
        if (!com.bich.shenron.client.renderer.ShenronVisualBudget.allowShake()) return;
        if (!visuals() || !CovenantClientConfig.REALITY_SHAKE.get() || CinematicMaterials.reduced()
                || CovenantClientConfig.REALITY_REDUCED_FLASH.get()) return;
        var v = view(event.getPartialTick());
        if (v == null) return;
        if(v.kind().closed() && v.field().state()==DomainTimeline.State.FORMING) {
            double u=v.age()/v.field().expansionTicks();
            double a=.27*smooth(u,.1,.22)*(1-smooth(u,.32,.4));
            event.setPitch(event.getPitch()+(float)(a*Math.sin(v.age()*1.37)));
        }
        double t = v.ending() ? v.collapse() * v.field().collapseTicks() - 10 :
                v.kind() == RelicEnergy.ABYSSAL && v.beat() < 40 ? v.beat() : v.age() - v.field().releaseTick();
        if (t < 0 || t > 33) return;
        double gain = v.intensity() * (1 - smooth(t, 1, 33)) * (v.ending() ? .32 : .69);
        event.setPitch(event.getPitch() + (float)(gain * Math.sin(1.77 * t)));
        event.setRoll(event.getRoll() + (float)(gain * .61 * Math.cos(t * 1.13)));
    }

    @SubscribeEvent public static void color(ViewportEvent.ComputeFogColor event) {
        if (current == null || !CinematicRenderPipeline.mainView() || !visuals() || !PhenomenonPresentation.clearView(event.getCamera())) return;
        var v = view(event.getPartialTick());
        if (v == null) return;
        int tint = switch (v.kind()) {
            case ABYSSAL -> 0x042734;
            case DESTRUCTION -> 0x500e0b;
            case ETERNITY -> 0x2b1449;
        };
        float blend = (float)(v.intensity() * (.29 + .42 * v.reveal()) * v.power() * CinematicMaterials.atmosphere());
        blend = Math.min(blend, ShaderPackState.active() ? .34f : .84f);
        event.setRed(event.getRed() + ((tint >> 16) / 255f - event.getRed()) * blend);
        event.setGreen(event.getGreen() + ((tint >> 8 & 255) / 255f - event.getGreen()) * blend);
        event.setBlue(event.getBlue() + ((tint & 255) / 255f - event.getBlue()) * blend);
    }

    @SubscribeEvent public static void fog(ViewportEvent.RenderFog event) {
        if (current == null || !CinematicRenderPipeline.mainView() || event.isCanceled() || !visuals() || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN
                || !PhenomenonPresentation.clearView(event.getCamera())) return;
        var v = view(event.getPartialTick());
        if (v == null) return;
        float f = (float)(v.intensity() * v.power() * v.reveal() * CinematicMaterials.atmosphere());
        if (ShaderPackState.active()) f *= .48f;
        if (f < .005f) return;
        event.setNearPlaneDistance(event.getNearPlaneDistance() * (1 - .35f * f));
        event.setFarPlaneDistance(event.getFarPlaneDistance() * (1 - (v.kind() == RelicEnergy.ETERNITY ? .06f : .2f) * f));
        event.setCanceled(true);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        level = null;
    }

    private static void reset() {
        if (current != null) CombatBursts.stop(cue(current.energy()), current.owner());
        current = null;
        absorption = null;
        relic = ItemStack.EMPTY;
        visibleRelic = ItemStack.EMPTY;
        caster = null;
        java.util.Arrays.fill(muzzles,null);
        localPlayer = null;
        DomainScene.clear();
        DomainAudio.clear();

    }
}
