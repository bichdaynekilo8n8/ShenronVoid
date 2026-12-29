package com.bich.shenron.client.event;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.entity.ShenronSummoningCageEntity;
import com.bich.shenron.registry.ModItems;
import com.bich.shenron.world.altar.AltarSigil;
import com.bich.shenron.world.altar.AltarSigilPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

import static com.bich.shenron.world.altar.AltarSigilPacket.Action.*;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class AltarSigilInput {
    private static ClientLevel level;
    private static boolean used;
    private static boolean chargingIntent;
    private static UUID lease;
    private static UUID released;
    private static long lastSent;

    private AltarSigilInput() {}

    @SubscribeEvent
    public static void press(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || mc.player == null || level == null) return;
        var scene = AltarSigilPacket.scene(level);
        if (!pointing(mc, scene.layout())) return;
        boolean empty = AltarSigil.emptyHands(mc.player);
        boolean sigil = mc.player.getMainHandItem().is(ModItems.SHATTERED_VOID_SIGIL.get())
                || mc.player.getOffhandItem().is(ModItems.SHATTERED_VOID_SIGIL.get());
        if (!empty && !sigil) return;

        if (used) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        used = true;
        if (empty && (mc.options.keyShift.isDown() || mc.player.isShiftKeyDown())) {
            // Choose the explicit charge gesture client-side. A delayed sneak packet
            // therefore cannot turn Shift+Use into the plain-use withdrawal.
            event.setCanceled(true);
            event.setSwingHand(false);
            chargingIntent = scene.stage() == AltarSigilPacket.Stage.INSERTED && scene.id() != null;
            lastSent = Long.MIN_VALUE;
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        reset(mc.level);
        if (level == null || mc.player == null || mc.getConnection() == null) return;
        var scene = AltarSigilPacket.scene(level);
        if (!mc.options.keyUse.isDown()) used = false;
        UUID admitted = scene.stage() == AltarSigilPacket.Stage.CHARGING
                && mc.player.getUUID().equals(scene.holder()) ? scene.lease() : null;
        if (admitted == null) released = null;
        boolean valid = chargingIntent && mc.screen == null && mc.options.keyUse.isDown()
                && (mc.options.keyShift.isDown() || mc.player.isShiftKeyDown())
                && AltarSigil.emptyHands(mc.player) && pointing(mc, scene.layout()) && scene.available();
        if (!valid) {
            UUID token = lease != null ? lease : admitted;
            if (token != null && !token.equals(released)) {
                PacketDistributor.sendToServer(new AltarSigilPacket.Input(token, RELEASE));
                released = token;
            }
            lease = null;
            chargingIntent = false;
            return;
        }
        long now = level.getGameTime();
        if (admitted != null) {
            if (!admitted.equals(lease) || ready(now)) {
                lease = admitted;
                send(lease, HOLD, now);
            }
        } else if (scene.stage() == AltarSigilPacket.Stage.INSERTED && lease == null) {
            if (ready(now)) send(scene.id(), BEGIN, now);
        } else {
            // Once a lease was admitted, a server cancellation requires a fresh press.
            lease = null;
            chargingIntent = false;
        }
    }

    private static boolean ready(long now) {
        return lastSent == Long.MIN_VALUE || now < lastSent || now - lastSent >= AltarSigil.SIGNAL_INTERVAL;
    }

    private static void send(UUID token, AltarSigilPacket.Action action, long now) {
        PacketDistributor.sendToServer(new AltarSigilPacket.Input(token, action));
        lastSent = now;
    }

    private static boolean pointing(Minecraft mc, int layout) {
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof ShenronSummoningCageEntity cage)
            return AltarSigil.aimsAtCage(mc.player, cage);
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && AltarSigil.target(layout, hit.getBlockPos()) && mc.player.canInteractWithBlock(hit.getBlockPos(), 0);
    }

    private static void reset(ClientLevel current) {
        if (level == current) return;
        level = current;
        used = false;
        chargingIntent = false;
        lease = null;
        released = null;
    }
}
