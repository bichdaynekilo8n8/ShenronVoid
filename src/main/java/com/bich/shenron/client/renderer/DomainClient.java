package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.RealityFracture;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.SovereignDomain;
import com.bich.shenron.world.fracture.DomainTimeline;
import net.minecraft.client.Minecraft;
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
    private static LivingEntity localPlayer;
    private static ItemStack visibleRelic = ItemStack.EMPTY;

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
    static int quality() {
        return CinematicMaterials.reduced() ? 0 : Math.min(SharedVfxPreview.quality().canonical().ordinal(),
                CovenantClientConfig.DOMAIN_QUALITY.get().ordinal());
    }
    static boolean visuals() { return CovenantClientConfig.REALITY_EFFECTS.get() && !ShaderPackState.shadowPass(); }
    static Vec3 absorption() { return absorption; }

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

    private static final Vec3[] muzzles=new Vec3[3];
    private static long muzzleTick = Long.MIN_VALUE;
    static Vec3 muzzle(int slot) {
        return level != null && level.getGameTime() - muzzleTick <= 2 ? muzzles[slot] : null;
    }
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

    static void head(LivingEntity boss, int socket, Vec3 at) {
        if (current != null && current.owner().equals(boss.getUUID()) && CinematicRenderPipeline.mainView()) {
            muzzles[socket] = at;
            muzzleTick = boss.level().getGameTime();
        }
    }

    static boolean owns(LivingEntity boss) {
        return current != null && current.live() && boss.level() == level && current.owner().equals(boss.getUUID());
    }

    static void tick(Minecraft mc) {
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
        current = next;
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
                    break;
                }
            }
        }
        if (now == last) return;
        if (visuals()) {
            DomainVfx.tick(level, v, player, now);
            DomainAudio.tick(v, now, !relic.isEmpty() && !hadRelic && next.live());
        } else {
            DomainVfx.clear();
            DomainAudio.clear();
        }
        last = now;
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

    @SubscribeEvent public static void unload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel() != level || level == null) return;
        reset();
        level = null;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        level = null;
    }

    private static void reset() {
        current = null;
        absorption = null;
        relic = ItemStack.EMPTY;
        visibleRelic = ItemStack.EMPTY;
        java.util.Arrays.fill(muzzles,null);
        localPlayer = null;
        muzzleTick = Long.MIN_VALUE;
        DomainVfx.clear();
        DomainAudio.clear();

    }
}
