package com.bich.shenron.world.fracture;

import com.bich.shenron.ShenronMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;

import java.util.UUID;

enum FractureAdvancement {
    END_OF_AN_ERA("end_of_an_era", 1),
    REALITY_IS_BREAKING("reality_is_breaking", 2),
    CHOSEN_FRAGMENT("the_chosen_fragment", 4),
    ABYSS("conqueror_of_the_abyss", 8),
    DESTRUCTION("conqueror_of_destruction", 16),
    ETERNITY("conqueror_of_eternity", 32),
    SOVEREIGN("sovereign_of_three_realms", 64),
    DEFYING_REALITY("defying_reality", 128),
    INTO_THE_UNKNOWN("into_the_unknown", 256);

    private static final FractureAdvancement[] ALL = values();
    final ResourceLocation id;
    private final int bit;

    FractureAdvancement(String name, int bit) {
        id = ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "fracture/" + name);
        this.bit = bit;
    }

    static FractureAdvancement forEnergy(RelicEnergy energy) {
        return switch (energy) {
            case ABYSSAL -> ABYSS;
            case DESTRUCTION -> DESTRUCTION;
            case ETERNITY -> ETERNITY;
        };
    }

    void grant(ServerPlayer player) {
        if (player instanceof FakePlayer) return;
        var advancement = player.server.getAdvancements().get(id);
        if (advancement != null) player.getAdvancements().award(advancement, "event");
    }

    void grant(MinecraftServer server, FractureData data, UUID playerId) {
        var player = server.getPlayerList().getPlayer(playerId);
        if (player != null) grant(player);
        else {
            data.pendingAdvancements.merge(playerId, bit, (a, b) -> a | b);
            data.setDirty();
        }
    }

    static void deliver(ServerPlayer player, FractureData data) {
        if (player instanceof FakePlayer) return;
        Integer pending = data.pendingAdvancements.remove(player.getUUID());
        if (pending == null) return;
        for (var achievement : ALL) if ((pending & achievement.bit) != 0) achievement.grant(player);
        data.setDirty();
    }
}
