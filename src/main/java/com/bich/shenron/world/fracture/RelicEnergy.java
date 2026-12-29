package com.bich.shenron.world.fracture;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import java.util.List;

public enum RelicEnergy {
    ABYSSAL(1, 0x55E5C0, Level.OVERWORLD, "abyssal"),
    DESTRUCTION(2, 0xFF653D, Level.NETHER, "destruction"),
    ETERNITY(4, 0xB079F7, Level.END, "eternity");

    public static final int ALL = 7;
    public static final int ABSORPTION_TICKS = 240;
    static final List<RelicEnergy> LIST = List.of(values());
    private final int bit;
    private final int color;
    private final ResourceKey<Level> realm;
    private final String key;

    RelicEnergy(int bit, int color, ResourceKey<Level> realm, String key) {
        this.bit = bit;
        this.color = color;
        this.realm = realm;
        this.key = key;
    }

    private static ResourceKey<Level> arena(String name) {
        return ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shenronvoid", name));
    }
    private static final ResourceKey<Level> SANCTUARY = arena("abyssal_sanctuary");
    private static final ResourceKey<Level> THRONE = arena("throne_of_ruin");
    public ResourceKey<Level> arena() { return realm; }
    ResourceKey<Level> legacyArena() {
        return switch (this) {
            case ABYSSAL -> SANCTUARY;
            case DESTRUCTION -> THRONE;
            case ETERNITY -> Level.END;
        };
    }
    public boolean closed() { return this != ETERNITY; }
    public boolean accepts(ResourceKey<Level> dimension) { return dimension == realm || dimension == legacyArena(); }
    public static boolean isolated(ResourceKey<Level> dimension) { return dimension == SANCTUARY || dimension == THRONE; }

    public int bit() { return bit; }
    public int color() { return color; }
    public int relicLight() {
        return switch (this) {
            case ABYSSAL -> 0x00e6c3;
            case DESTRUCTION -> 0xff2418;
            case ETERNITY -> 0x922bff;
        };
    }
    String key() { return key; }
    public ResourceKey<Level> realm() { return realm; }
    public boolean present(int mask) { return (mask & bit) != 0; }
    public int addTo(int mask) { return mask | bit; }
    public static boolean awakened(int mask) { return (mask & ALL) == ALL; }
    public Component displayName() { return Component.translatable("item.shenronvoid.skyfracture_relic.energy." + key); }
    public Component hint() { return Component.translatable("item.shenronvoid.skyfracture_relic.hint." + key); }

    static RelicEnergy forRealm(ResourceKey<Level> realm) {
        for (var energy : LIST) if (energy.realm == realm) return energy;
        return null;
    }
}
