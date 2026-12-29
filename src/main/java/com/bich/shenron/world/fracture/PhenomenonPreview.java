package com.bich.shenron.world.fracture;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static com.bich.shenron.world.fracture.FracturePacket.Kind;

public final class PhenomenonPreview {
    private static final Kind[] KINDS = java.util.Arrays.stream(Kind.values())
            .filter(Kind::environmental).toArray(Kind[]::new);

    private PhenomenonPreview() {}

    public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
        var events = Commands.literal("preview");
        var cancel = Commands.literal("stop");
        for (var kind : KINDS) {
            cancel.then(Commands.literal(kind.name().toLowerCase(Locale.ROOT)).executes(c -> stop(c.getSource(), kind)));
            events.then(Commands.literal(kind.name().toLowerCase(Locale.ROOT))
                    .then(Commands.argument("stage", IntegerArgumentType.integer(0, 3))
                            .executes(c -> preview(c.getSource(), kind, IntegerArgumentType.getInteger(c, "stage"), 0))
                            .then(Commands.argument("start_age", IntegerArgumentType.integer(0, FractureTimeline.RETURN_END - 1))
                                    .executes(c -> preview(c.getSource(), kind, IntegerArgumentType.getInteger(c, "stage"),
                                            IntegerArgumentType.getInteger(c, "start_age"))))));
        }
        events.then(cancel).then(Commands.literal("clear").executes(c -> stop(c.getSource(), null)));
        root.then(Commands.literal("fracture").then(events));
    }

    private static int stop(CommandSourceStack source, Kind kind) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var level = player.serverLevel();
        var realm = PhenomenonRules.Realm.of(level.dimension());
        if (realm == null) return 0;
        int control = kind == null ? FracturePacket.PREVIEW_CLEAR : FracturePacket.PREVIEW_STOP;
        var data = FractureData.get(level.getServer());
        var scene = new FracturePacket.Phenomenon(realm, 0, 1, java.util.List.of(), 0, true);
        FracturePacket.send(player, data, new FracturePacket.Effect(kind == null ? Kind.DUST : kind,
                player.position(), control, null, null, 0, level.getGameTime(), 1, 0, scene));
        source.sendSuccess(() -> Component.literal(kind == null ? "Cleared fracture previews."
                : "Stopped previewing " + kind + "."), false);
        return 1;
    }

    private static int preview(CommandSourceStack source, Kind kind, int stage, int offset) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        var level = player.serverLevel();
        var realm = PhenomenonRules.Realm.of(level.dimension());
        if (realm == null || (kind == Kind.RETURN || kind == Kind.BLACK_SUN) && realm != PhenomenonRules.Realm.OVERWORLD) {
            source.sendFailure(Component.literal("This preview requires its supported dimension."));
            return 0;
        }
        if (kind == Kind.RESONANCE && !heldRelic(player.getMainHandItem()) && !heldRelic(player.getOffhandItem())) {
            source.sendFailure(Component.literal("Hold the revealed Skyfracture Relic in either hand to preview its resonance."));
            return 0;
        }
        var data = FractureData.get(level.getServer());
        long seed = java.util.concurrent.ThreadLocalRandom.current().nextLong();
        int duration = kind.duration();
        for (var definition : PhenomenonSites.local(realm))
            if (definition.kind() == kind) duration = definition.duration(stage);
        if (offset >= duration) {
            source.sendFailure(Component.literal("Start age must be below " + duration + " ticks."));
            return 0;
        }
        var site = PhenomenonSites.locate(kind, realm, player, data, stage, duration, seed);
        if (site == null) {
            source.sendFailure(Component.literal("No loaded site meets the preview geometry. Try an open area."));
            return 0;
        }
        int previewStrikes = FractureField.strikeEvent(kind) ? (1 << site.tracks().size()) - 1 : 0;
        var contacts = new java.util.ArrayList<FracturePacket.DebrisContact>();
        if (FractureField.lightDebris(kind)) {
            var paths = FractureField.flights(kind, seed, site.tracks());
            for (int i = 0; i < paths.length; i++) {
                var path = paths[i];
                for (int age = path.launch; age < Math.min(duration, path.launch + 81) && path.stopped == Integer.MAX_VALUE; age++)
                    path.advance(level, age);
                if (path.contactFace != null && !path.cancelled)
                    contacts.add(new FracturePacket.DebrisContact(i, path.stopped, path.point, path.contactFace));
            }
        }
        var phenomenon = new FracturePacket.Phenomenon(realm, seed, duration, site.tracks(), previewStrikes, true, java.util.List.copyOf(contacts));
        int actor = kind == Kind.RESONANCE ? player.getId() : 0;
        var effect = new FracturePacket.Effect(kind, site.origin(), actor, actor == 0 ? null : player.position(), null,
                realm.intensity(stage), level.getGameTime() - offset, offset, (1 << stage) - 1, phenomenon);
        FracturePacket.send(player, data, effect);
        source.sendSuccess(() -> Component.literal("Previewing " + kind + " at stage " + stage + "."), false);
        return 1;
    }

    private static boolean heldRelic(net.minecraft.world.item.ItemStack stack) {
        return RealityFracture.isRelic(stack) && stack.has(RelicComponents.SEAL.get())
                && !com.bich.shenron.item.SkyfractureRelicItem.veiled(stack);
    }
}