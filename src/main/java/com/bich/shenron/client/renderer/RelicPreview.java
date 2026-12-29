package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.FracturePacket.ActiveEffect;
import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.FractureTimeline;
import com.bich.shenron.world.fracture.RelicEnergy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Local gallery receipts run through the live Relic renderer without writing gameplay state. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class RelicPreview {
    private record Shot(String name, Kind kind, RelicEnergy energy, boolean cancel) {
        int duration() {
            if (kind==null) return FractureTimeline.CLAIM-208;
            return cancel ? 136 : kind.duration();
        }
    }

    private static final List<Shot> GALLERY = List.of(
            new Shot("formation",null,null,false),
            new Shot("pickup",Kind.CLAIM,null,false),
            new Shot("abyssal_target",Kind.RELIC_TARGET,RelicEnergy.ABYSSAL,false),
            new Shot("abyssal_resonance",Kind.RELIC_CHANNEL,RelicEnergy.ABYSSAL,false),
            new Shot("abyssal_awakening",Kind.AWAKENING,RelicEnergy.ABYSSAL,false),
            new Shot("destruction_target",Kind.RELIC_TARGET,RelicEnergy.DESTRUCTION,false),
            new Shot("destruction_resonance",Kind.RELIC_CHANNEL,RelicEnergy.DESTRUCTION,false),
            new Shot("destruction_awakening",Kind.AWAKENING,RelicEnergy.DESTRUCTION,false),
            new Shot("eternity_target",Kind.RELIC_TARGET,RelicEnergy.ETERNITY,false),
            new Shot("eternity_resonance",Kind.RELIC_CHANNEL,RelicEnergy.ETERNITY,false),
            new Shot("eternity_awakening",Kind.AWAKENING,RelicEnergy.ETERNITY,false),
            new Shot("channel_cancel",Kind.RELIC_CHANNEL,RelicEnergy.ABYSSAL,true),
            new Shot("abyssal_absorption",Kind.ABSORPTION,RelicEnergy.ABYSSAL,false),
            new Shot("destruction_absorption",Kind.ABSORPTION,RelicEnergy.DESTRUCTION,false),
            new Shot("eternity_absorption",Kind.ABSORPTION,RelicEnergy.ETERNITY,false),
            new Shot("final_convergence",Kind.FINAL_CONVERGENCE,null,false));

    private static ClientLevel level;
    private static List<Shot> shots = List.of();
    private static int index;
    private static long start;
    private static Vec3 site, beyond;
    private static ActiveEffect active;
    private static FracturePacket.Received scene;

    private RelicPreview() {}

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        var relic = Commands.literal("relic")
                .then(Commands.literal("gallery").executes(ctx -> gallery()))
                .then(Commands.literal("stop").executes(ctx -> { clear(); return 1; }));
        var preview = Commands.literal("preview");
        for (var shot : GALLERY) {
            preview.then(Commands.literal(shot.name()).executes(ctx -> begin(List.of(shot))));
        }
        event.getDispatcher().register(Commands.literal("shenvfx").then(relic.then(preview)));
    }

    static int gallery() { return begin(GALLERY); }

    private static int begin(List<Shot> configured) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return 0;
        clear();
        level=mc.level;
        shots=configured;
        var forward=mc.player.getLookAngle().multiply(1,0,1).normalize();
        site=mc.player.position().add(forward.scale(8));
        beyond=site.add(forward.scale(6)).add(forward.cross(SkillMeshes.UP).scale(4));
        select(level.getGameTime());
        return 1;
    }

    private static void select(long tick) {
        var shot=shots.get(index);
        var player=Minecraft.getInstance().player;
        start=tick;
        active=null;
        scene=null;
        if (shot.kind()==null) {
            var timeline=new FracturePacket.Scene(208,beyond,site,player.getYRot(),site.add(0,-3.5,0));
            scene=new FracturePacket.Received(new FracturePacket(true,false,false,0,false,false,timeline,null),tick);
        } else {
            boolean link=shot.kind().relicLink();
            var receiptLink=link ? new FracturePacket.Link(new UUID(0,1),player.getId(),RelicHand.offHand(player)) : null;
            var from=shot.kind()==Kind.FINAL_CONVERGENCE ? player.position() : site;
            if (shot.kind()==Kind.ABSORPTION) from=beyond.add(0,1.5,0);
            int actor=link || shot.kind()==Kind.AWAKENING ? -1 : player.getId();
            var effect=new Effect(shot.kind(),from,actor,RelicHand.destination(player,shot.energy(),0),
                    shot.energy(),1,tick,0,player.getMainHandItem().getOrDefault(
                            com.bich.shenron.world.fracture.RelicComponents.ENERGY.get(),0),null,receiptLink);
            active=new ActiveEffect(effect,tick);
        }
        player.displayClientMessage(Component.literal("Relic VFX · "+shot.name()),true);
    }

    static Iterable<ActiveEffect> effects(ClientLevel world) {
        var live=FracturePacket.clientEffects(world);
        advance(world);
        if (active==null || interrupted(active.effect())) return live;
        var combined=new ArrayList<ActiveEffect>();
        live.forEach(combined::add);
        combined.add(active);
        return combined;
    }

    static FracturePacket.Received scene(ClientLevel world) {
        var live=FracturePacket.clientScene(world);
        advance(world);
        return live==null ? scene : live;
    }

    static boolean owns(Effect effect) { return active!=null && effect==active.effect(); }

    static boolean interrupted(Effect effect) {
        return owns(effect) && shots.get(index).cancel() && level.getGameTime()-start>=112;
    }

    private static void advance(ClientLevel world) {
        if (level==null) return;
        if (world!=level || Minecraft.getInstance().player==null) {
            clear();
        } else if (world.getGameTime()-start>=shots.get(index).duration()) {
            if (++index==shots.size()) clear();
            else select(world.getGameTime());
        }
    }

    private static void clear() {
        level=null;
        index=0;
        shots=List.of();
        active=null;
        scene=null;
    }
}
