package com.bich.shenron.client.renderer;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Client-only gateway for the asset-backed attack effects. */
public final class SkillMeshes {
    public enum Asset {
        DRAGON_SKULL("dragon_skull", "skills/shadow_coat", null),
        DRAGON_JAW("dragon_jaw", "skills/shadow_coat", null),
        INHERITED_EDGE("inherited_slash", "inherited_slash/blade", "models/vfx/inherited_slash.obj"),
        INHERITED_IMPACT("flat", "inherited_slash/impact", null),
        INHERITED_FLOW("column", "inherited_heal/flow", null),
        INHERITED_PULSE("flat", "inherited_heal/pulse", null),
        INHERITED_CORE("orb", "inherited_heal/core", null),
        LASER_MARK("flat"), LASER_COLUMN("column"), LASER_BURST("flat"), SKY_RIFT("flat"),
        SHADOW_GATE("flat"), SHADOW_MANTLE("veil"), SWORD_WAKE("arc"), SWORD_FAULT("flat"), SWORD_TELEGRAPH("sector"),
        CURSE_SEAL("flat"), CURSE_EDGE("walls"), CURSE_FOG("veil"), GRASP_LINK("column"), GRASP_CONTACT("flat"),
        CLONE_BIRTH("spire"), CLONE_FOG("veil"), TORNADO("tornado"), TORNADO_DUST("flat"), TORNADO_EDGE("walls"),
        BLACK_CORE("orb"), ACCRETION("flat"), BLACK_COLLAPSE("flat"),
        BARRAGE_BLADE("crescent"), BARRAGE_IMPACT("flat"), ARROW("arrow"), ARROW_CONTACT("flat"),
        RADIAL_BLADE("radial"), RADIAL_IMPACT("flat"),
        REFLECT_SHELL("orb"), REFLECT_HIT("flat"), BEAM_PLASMA("column"), BEAM_CORE("column"),
        BEAM_CONTACT("flat"), BEAM_CHARGE("orb"), ABSORPTION_BREAK("facets"), ABSORPTION_FLOW("column"),
        ORB_CORE("orb"), ORB_PLASMA("facets"), ORB_BURST("flat"), FIST_CHARGE("facets"),
        FIST_IMPULSE("column"), FIST_HIT("flat"), INJURY_MARK("flat"),
        LINDVER_GATE("flat"), LINDVER_SIGIL("flat"), SHADOW_COAT("veil"),
        SHADOW_WEAPON("arc"), ULTIMATE_GATE("spire"), LINDVER_BEAM("column_box"), LINDVER_CONTACT("flat"),
        ANNIHILATION_CORE("orb"), ANNIHILATION_INTAKE("facets"), ANNIHILATION_FRONT("flat"),
        DOMINION_CLOCK("flat"), DOMINION_FIELD("walls"), STORM_CLOUD("veil"), STORM_MARK("flat"),
        STORM_BOLT("bolt"), STORM_CONTACT("flat"), MIRROR_GLASS("mirror"), MIRROR_SHARDS("facets"),
        METEOR("rock"), METEOR_RIFT("flat"), METEOR_WARN("flat"), METEOR_CRATER("flat"), SHIELD_ASSEMBLY("facets"),
        SHIELD_PULSE("orb"), TELEPORT_DEPARTURE("mirror"), TELEPORT_ARRIVAL("spire"),
        ORBITAL_PANEL("shield"), ORBITAL_CRACK("shield"), ORBITAL_BREAK("facets"),
        DOMAIN_CLOCK("flat"), DOMAIN_WALL("round_walls"), WARDEN_SCULK("flat"), WARDEN_SPORE("spire"),
        SCYTHE_WAKE("arc"), SCYTHE_CONTACT("flat"), CELESTIAL_GATE("mirror"), CELESTIAL_PLANET("orb"),
        CELESTIAL_ATMOSPHERE("orb"), CELESTIAL_SHOCK("flat"), COMMAND_DECREE("flat"),
        COMMAND_WALL("walls"), COMMAND_SUBJECT("spire"), COMMAND_VIOLATION("facets"),
        VORTEX_CORE("vortex"), VORTEX_PLASMA("vortex"), INVERSION_RIP("flat"), INVERSION_VEIL("facets"),
        KNUCKLE_CORE("orb"), KNUCKLE_WAKE("arc"), KNUCKLE_CONTACT("flat"),
        PULSE_CORE("orb"), PULSE_BOLT("arrow"), PULSE_RUPTURE("flat"),
        ARCHERY_BOW("casting_bow"), ARCHERY_DISSIPATE("facets"),
        BOSS_RIFT("mirror"), NOVA_PRESSURE("orb"), NOVA_FRONT("flat"), COUNTER_FRONT("flat"),
        SILVER_WARD("orb"), SILVER_SHARDS("facets"), SILVER_MARK("flat"),
        ULTIMATE_SIGIL("flat"), ULTIMATE_CRATER("flat"),
        VORTEX_FRAGMENTS("facets"), WARDEN_SONIC("column"), WARDEN_CLAW("arc"),
        DARK_METEOR_SHARD("rock"), DARK_METEOR_SEAL("flat"), DARK_METEOR_FAULT("flat"),
        RAGE_MANTLE("veil"), RAGE_EMBERS("facets"), RAGE_CORE("orb"), AWAKENING_SHOCK("flat"),
        SUMMON_SEAL("flat"), SUMMON_MOTES("facets"),
        SUMMON_RUNES("plane", "cinematic/summon/runes", "models/vfx/cinematic/summon/plane.obj"),
        RELIC_ABYSS_CORE("core", "relic/abyss_core", "models/vfx/relic/abyss_core.obj"),
        RELIC_ABYSS_FLOW("flow", "relic/abyss_flow", "models/vfx/relic/abyss_flow.obj"),
        RELIC_ABYSS_BURST("flat", "relic/abyss_burst", null),
        RELIC_RUIN_CORE("core", "relic/ruin_core", "models/vfx/relic/ruin_core.obj"),
        RELIC_RUIN_FLOW("flow", "relic/ruin_flow", "models/vfx/relic/ruin_flow.obj"),
        RELIC_RUIN_BURST("flat", "relic/ruin_burst", null),
        RELIC_ETERNITY_CORE("core", "relic/eternity_core", "models/vfx/relic/eternity_core.obj"),
        RELIC_ETERNITY_FLOW("flow", "relic/eternity_flow", "models/vfx/relic/eternity_flow.obj"),
        RELIC_ETERNITY_BURST("flat", "relic/eternity_burst", null),
        RELIC_SILVER_CORE("core", "relic/silver_core", "models/vfx/relic/silver_core.obj"),
        RELIC_SILVER_FLOW("flow", "relic/silver_flow", "models/vfx/relic/silver_flow.obj"),
        RELIC_SILVER_BURST("flat", "relic/silver_burst", null),
        RELIC_CONVERGENCE_CORE("core", "relic/convergence_core", "models/vfx/relic/convergence_core.obj"),
        RELIC_CONVERGENCE_FLOW("flow", "relic/convergence_flow", "models/vfx/relic/convergence_flow.obj"),
        RELIC_CONVERGENCE_BURST("flat", "relic/convergence_burst", null),
        GATEWAY_CORE_ABYSS("core", "relic/abyss_core", "models/vfx/relic/abyss_core.obj"),
        GATEWAY_CORE_RUIN("core", "relic/ruin_core", "models/vfx/relic/ruin_core.obj"),
        GATEWAY_CORE_ETERNITY("core", "relic/eternity_core", "models/vfx/relic/eternity_core.obj"),
        GATEWAY_CORE_CONVERGENCE("core", "relic/convergence_core", "models/vfx/relic/convergence_core.obj"),
        GATEWAY_PILLAR_ABYSS("pillar_abyss", "gateway/abyss_pillar", "models/vfx/gateway/pillar_abyss.obj"),
        GATEWAY_BEND_ABYSS("bend_abyss", "gateway/abyss_pillar", "models/vfx/gateway/bend_abyss.obj"),
        GATEWAY_AURA_ABYSS("aura_abyss", "gateway/abyss_aura", "models/vfx/gateway/aura_abyss.obj"),
        GATEWAY_SIGIL_ABYSS("flat", "gateway/abyss_sigil", null),
        GATEWAY_IMPACT_ABYSS("flat", "gateway/abyss_impact", null),
        GATEWAY_PILLAR_RUIN("pillar_ruin", "gateway/ruin_pillar", "models/vfx/gateway/pillar_ruin.obj"),
        GATEWAY_BEND_RUIN("bend_ruin", "gateway/ruin_pillar", "models/vfx/gateway/bend_ruin.obj"),
        GATEWAY_AURA_RUIN("aura_ruin", "gateway/ruin_aura", "models/vfx/gateway/aura_ruin.obj"),
        GATEWAY_SIGIL_RUIN("flat", "gateway/ruin_sigil", null),
        GATEWAY_IMPACT_RUIN("flat", "gateway/ruin_impact", null),
        GATEWAY_PILLAR_ETERNITY("pillar_eternity", "gateway/eternity_pillar", "models/vfx/gateway/pillar_eternity.obj"),
        GATEWAY_BEND_ETERNITY("bend_eternity", "gateway/eternity_pillar", "models/vfx/gateway/bend_eternity.obj"),
        GATEWAY_AURA_ETERNITY("aura_eternity", "gateway/eternity_aura", "models/vfx/gateway/aura_eternity.obj"),
        GATEWAY_SIGIL_ETERNITY("flat", "gateway/eternity_sigil", null),
        GATEWAY_IMPACT_ETERNITY("flat", "gateway/eternity_impact", null),
        TRANSITION_SILVER_SHARD("silver_shard", "transitions/silver_shard", "models/vfx/transitions/silver_shard.obj"),
        TRANSITION_CORRODED_PLATE("corroded_plate", "transitions/corroded_plate", "models/vfx/transitions/corroded_plate.obj"),
        TRANSITION_COVENANT_CRYSTAL("covenant_crystal", "transitions/covenant_crystal", "models/vfx/transitions/covenant_crystal.obj"),
        TRANSITION_CROWN("sovereign_crown", "transitions/sovereign_crown", "models/vfx/transitions/sovereign_crown.obj"),
        TRANSITION_SOUL("rebirth_soul", "transitions/rebirth_soul", "models/vfx/transitions/rebirth_soul.obj"),
        TRANSITION_MANTLE("mantle", "transitions/sovereign_mantle", "models/vfx/transitions/mantle.obj"),
        TRANSITION_SILVER_FLOW("ribbon", "transitions/silver_flow", "models/vfx/transitions/ribbon.obj"),
        TRANSITION_ABYSS_FLOW("ribbon", "transitions/abyss_flow", "models/vfx/transitions/ribbon.obj"),
        TRANSITION_RAGE_FLAME("soul_flame", "transitions/rage_flame", "models/vfx/transitions/soul_flame.obj"),
        TRANSITION_RAGE_BOLT("filament", "transitions/rage_bolt", "models/vfx/transitions/filament.obj"),
        TRANSITION_SILVER_BOLT("filament", "transitions/silver_flow", "models/vfx/transitions/filament.obj"),
        TRANSITION_ABYSS_BOLT("filament", "transitions/abyss_flow", "models/vfx/transitions/filament.obj"),
        TRANSITION_ABYSS_RIFT("abyss_rift", "transitions/abyss_rift", "models/vfx/transitions/abyss_rift.obj"),
        TRANSITION_ABYSS_RIM("abyss_rim", "transitions/abyss_rim", "models/vfx/transitions/abyss_rim.obj"),
        TRANSITION_INVOCATION_RIFT("invocation_rift", "transitions/invocation_rift", "models/vfx/transitions/invocation_rift.obj"),
        TRANSITION_INVOCATION_RIM("invocation_rim", "transitions/invocation_rim", "models/vfx/transitions/invocation_rim.obj"),
        TRANSITION_INVOCATION_EYES("decal", "transitions/invocation_eyes", "models/vfx/transitions/decal.obj"),
        TRANSITION_CHAIN("chain", "transitions/chain", "models/vfx/transitions/chain.obj"),
        TRANSITION_SILVER_GROUND("decal", "transitions/silver_ground", "models/vfx/transitions/decal.obj"),
        TRANSITION_ABYSS_GROUND("decal", "transitions/abyss_ground", "models/vfx/transitions/decal.obj"),
        TRANSITION_INVOCATION_GROUND("decal", "transitions/invocation_ground", "models/vfx/transitions/decal.obj"),
        TRANSITION_SOVEREIGN_GROUND("decal", "transitions/sovereign_ground", "models/vfx/transitions/decal.obj"),
        TRANSITION_SILVER_WAVE("pressure", "transitions/silver_wake", "models/vfx/transitions/pressure.obj"),
        TRANSITION_ABYSS_WAVE("pressure", "transitions/abyss_wake", "models/vfx/transitions/pressure.obj"),
        TRANSITION_SOVEREIGN_WAVE("pressure", "transitions/sovereign_wake", "models/vfx/transitions/pressure.obj"),
        PUNISHMENT_GATE("gate", "punishment/gate", "models/vfx/punishment/gate.obj"),
        PUNISHMENT_VAULT("vault", "punishment/vault", "models/vfx/punishment/vault.obj"),
        PUNISHMENT_STORM("storm", "punishment/storm", "models/vfx/punishment/storm.obj"),
        PUNISHMENT_SCLERA("sclera", "punishment/sclera", "models/vfx/punishment/sclera.obj"),
        PUNISHMENT_IRIS("iris", "punishment/iris", "models/vfx/punishment/iris.obj"),
        PUNISHMENT_IRIS_VERDICT("iris", "punishment/iris_verdict", "models/vfx/punishment/iris.obj"),
        PUNISHMENT_SMOKE("plasma", "punishment/smoke", "models/vfx/punishment/plasma.obj"),
        PUNISHMENT_LID_UPPER("lid_upper", "punishment/lid", "models/vfx/punishment/lid_upper.obj"),
        PUNISHMENT_LID_LOWER("lid_lower", "punishment/lid", "models/vfx/punishment/lid_lower.obj"),
        PUNISHMENT_SEAL("seal", "punishment/seal", "models/vfx/punishment/seal.obj"),
        PUNISHMENT_CONDEMN("seal", "punishment/condemn", "models/vfx/punishment/seal.obj"),
        PUNISHMENT_FAULT("seal", "punishment/fault", "models/vfx/punishment/seal.obj"),
        PUNISHMENT_LANCE("lance", "punishment/lance", "models/vfx/punishment/lance.obj"),
        PUNISHMENT_PLASMA("plasma", "punishment/plasma", "models/vfx/punishment/plasma.obj"),
        PUNISHMENT_CONDUIT("conduit", "punishment/conduit", "models/vfx/punishment/conduit.obj"),
        PUNISHMENT_BOLT("bolt", "punishment/bolt", "models/vfx/punishment/bolt.obj"),
        PUNISHMENT_WAKE("wake", "punishment/wake", "models/vfx/punishment/wake.obj"),
        PUNISHMENT_DEBRIS("debris", "punishment/debris", "models/vfx/punishment/debris.obj"),
        GATEWAY_RIM("rim", "gateway/eclipse_rim", "models/vfx/gateway/rim.obj"),
        GATEWAY_ABYSS_SURFACE("veil", "gateway/eclipse_abyss", "models/vfx/gateway/veil.obj"),
        GATEWAY_NEBULA_SURFACE("veil", "gateway/eclipse_nebula", "models/vfx/gateway/veil.obj"),
        GATEWAY_ISLANDS("veil", "gateway/eclipse_islands", "models/vfx/gateway/veil.obj"),
        GATEWAY_SHARD("shard", "gateway/eclipse_shard", "models/vfx/gateway/eclipse_shard.obj"),
        GATEWAY_GROUND("flat", "gateway/eclipse_ground", null),
        GATEWAY_ARROW("flat", "gateway/arrow", null),
        GATEWAY_SIGIL("flat", "gateway/sigil", null),
        GATEWAY_INVALID("flat", "gateway/invalid", null),
        GATEWAY_SHOCK("flat", "gateway/shock", null),
        GATEWAY_HORIZON("horizon", "gateway/horizon", "models/vfx/skills/orb.obj"),
        GATEWAY_CLOUD("cloud", "gateway/mist", "models/vfx/skills/vortex.obj"),
        GATEWAY_WIND("wind", "gateway/mist", "models/vfx/skills/veil.obj"),
        GATEWAY_RUIN_ARC("ruin_arc", "gateway/ruin_arc", "models/vfx/gateway/bolt_1.obj"),
        GATEWAY_BOLT_0("bolt_0", "gateway/bolt", "models/vfx/gateway/bolt_0.obj"),
        GATEWAY_BOLT_1("bolt_1", "gateway/bolt", "models/vfx/gateway/bolt_1.obj"),
        GATEWAY_BOLT_2("bolt_2", "gateway/bolt", "models/vfx/gateway/bolt_2.obj");

        final String model;
        private final String customTexture, mesh;
        Asset(String model) { this(model, null, null); }
        Asset(String model, String customTexture, String customMesh) {
            this.model = model;
            this.customTexture = customTexture;
            this.mesh = customMesh == null ? "models/vfx/skills/" + model + ".obj" : customMesh;
        }
        String resource() { return name().toLowerCase(java.util.Locale.ROOT); }
        String texturePath() { return "textures/vfx/" + (customTexture == null ? "skills/" + resource() : customTexture) + ".png"; }
        String meshPath() { return mesh; }

        boolean flipbook() { return model.equals("flat") && customTexture == null || relic()
                || this == GATEWAY_ABYSS_SURFACE || this == GATEWAY_NEBULA_SURFACE
                || this == GATEWAY_ISLANDS || this == GATEWAY_RIM || punishment() || name().startsWith("TRANSITION_"); }

        boolean punishment() { return name().startsWith("PUNISHMENT_"); }

        boolean gateway() { return name().startsWith("GATEWAY_"); }

        boolean relic() { return customTexture != null && customTexture.startsWith("relic/"); }

        String relicTrail() {
            return relic() && customTexture.endsWith("_core") ? "textures/vfx/" + customTexture.replace("_core","_trail") + ".png" : null;
        }

        boolean solid() {
            return switch (this) {
                case BLACK_CORE, ORB_CORE, CELESTIAL_PLANET, METEOR, DARK_METEOR_SHARD, ARROW, ORBITAL_PANEL -> true;
                default -> false;
            };
        }
    }

    public enum Priority { DECORATION, BODY, CUE, TELEGRAPH }

    public record Key(Object owner, long cast, int slot) {}

    public static final Vec3 UP = new Vec3(0, 1, 0);
    public static final Vec3 FORWARD = new Vec3(0, 0, 1);

    private SkillMeshes() {}

    public static boolean frame(RenderLevelStageEvent event) {
        return CinematicRenderPipeline.opaque(event);
    }

    /** World-space socket from a camera-relative Gecko pose, captured before the layer unwinds. */
    public static Vec3 socket(com.mojang.blaze3d.vertex.PoseStack pose, double x, double y, double z) {
        var point = pose.last().pose().transformPosition((float) x, (float) y, (float) z, new org.joml.Vector3f());
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().add(new Vec3(point));
    }

    public static void model(Asset asset, Object key, Vec3 position, Vec3 direction,
                             double width, double height, double depth, double chroma, double age, Priority priority) {
        place(asset, key, position, direction, width, height, depth, chroma, age, priority, false);
    }

    public static void ground(Asset asset, Object key, Vec3 center, double halfWidth, double halfDepth,
                              double opacity, double age, Priority priority) {
        model(asset, key, center, FORWARD, halfWidth, 1, halfDepth, opacity, age, priority);
    }

    public static void surface(Asset asset, Object key, Vec3 position, Vec3 normal, double width, double depth,
                               double opacity, double age, Priority priority) {
        place(asset, key, position, normal, width, 1, depth, opacity, age, priority, true);
    }

    public static void beam(Asset asset, Object key, Vec3 from, Vec3 to, double width,
                            double opacity, double age, Priority priority) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() <= 1e-8) return;
        model(asset, key, from, axis, width, width, axis.length(), opacity, age, priority);
    }

    public static void stop(Asset asset, Object key) {
        if (!CinematicRenderPipeline.mainView()) return;
        var trail = new TrailKey(asset, key);
        PhotonSkillVfx.stop(trail);
        SovereignAssetRenderer.stop(asset, key);
    }

    public static void orientedMesh(Asset asset, Object key, Vec3 position, org.joml.Quaternionfc rotation,
                                    double opacity, Priority priority) {
        var client = Minecraft.getInstance();
        if (client.level == null || !CinematicRenderPipeline.mainView() || !client.gameRenderer.getMainCamera().isInitialized()
                || !Double.isFinite(position.lengthSqr() + opacity) || opacity <= .008) return;
        double distance = client.gameRenderer.getMainCamera().getPosition().distanceTo(position);
        if (!ShenronVisualBudget.visible(priority, client.options.particles().get().getId() >= 2, distance, 2)) return;
        SovereignAssetRenderer.submitRotated(asset, key, position, rotation, opacity, priority, distance);
    }

    static int atlasFrame(double age) { return Math.floorMod((int) Math.floor(age * .5), 4); }

    private static void place(Asset asset, Object key, Vec3 position, Vec3 direction,
                              double width, double height, double depth, double opacity, double age,
                              Priority priority, boolean surface) {
        var client = Minecraft.getInstance();
        var level = client.level;
        if (level == null || !CinematicRenderPipeline.mainView() || !client.gameRenderer.getMainCamera().isInitialized()
                || !(width > 0 && height > 0 && depth > 0 && opacity > .008)
                || !Double.isFinite(width + height + depth + age + opacity)
                || !Double.isFinite(position.lengthSqr() + direction.lengthSqr()) || direction.lengthSqr() < 1e-10) return;
        boolean reduced = client.options.particles().get().getId() >= 2;
        double distance = client.gameRenderer.getMainCamera().getPosition().distanceTo(position);
        double reach = Math.min(4096, Math.max(width, Math.max(height, depth)));
        if (!ShenronVisualBudget.visible(priority, reduced, distance, reach)
                && !((asset == Asset.CELESTIAL_PLANET || asset == Asset.CELESTIAL_ATMOSPHERE
                    || asset == Asset.CELESTIAL_GATE || asset == Asset.CELESTIAL_SHOCK) && distance < 960 + reach)
                && !(asset.relic() && priority != Priority.DECORATION && distance < 264)) return;
        if (SovereignAssetRenderer.submit(asset, key, position, direction, width, height, depth, opacity, age,
                priority, surface, distance)) accents(level, asset, key, position, opacity);
    }

    private record TrailKey(Asset asset, Object owner) {}

    private static void accents(net.minecraft.client.multiplayer.ClientLevel level, Asset asset, Object owner,
                                Vec3 at, double opacity) {
        int rgb = switch (asset) {
            case WARDEN_SONIC, RELIC_ABYSS_CORE, INHERITED_CORE, GATEWAY_CORE_ABYSS -> 0x00E6C3;
            case METEOR, DARK_METEOR_SHARD, RELIC_RUIN_CORE, GATEWAY_CORE_RUIN, GATEWAY_RUIN_ARC -> 0xFF341F;
            case GATEWAY_CORE_ETERNITY, GATEWAY_CORE_CONVERGENCE, GATEWAY_BOLT_0, GATEWAY_BOLT_1, GATEWAY_BOLT_2 -> 0xA72FFF;
            case BEAM_CORE, FIST_CHARGE, LASER_COLUMN, SWORD_WAKE, SILVER_WARD, RELIC_SILVER_CORE -> 0xB8D4FF;
            case LINDVER_BEAM, ORB_CORE, PULSE_BOLT, SHADOW_WEAPON, SCYTHE_WAKE, STORM_BOLT,
                    RELIC_ETERNITY_CORE, RELIC_CONVERGENCE_CORE, VORTEX_PLASMA -> 0x9D48FF;
            default -> 0;
        };
        if (asset.gateway() && !com.bich.shenron.world.altar.CovenantClientConfig.GATEWAY_LIGHTS.get()) return;
        if (rgb != 0) CinematicLights.fx(owner, asset.name(), at, rgb, .52 * opacity, asset.relic() ? 7 : 11);
        if (CinematicMaterials.reduced()) return;
        String texture = asset.relicTrail();
        if (texture == null) {
            String look = switch (asset) {
                case ARROW -> "arrow";
                case METEOR -> "meteor";
                case DARK_METEOR_SHARD, ORB_CORE, PULSE_BOLT -> "orb";
                case BARRAGE_BLADE, KNUCKLE_WAKE, SWORD_WAKE, SCYTHE_WAKE, SHADOW_WEAPON -> "barrage";
                default -> null;
            };
            if (look == null) return;
            texture = "textures/vfx/skills/trail_" + look + ".png";
        }
        var key = new TrailKey(asset, owner);
        int lifetime = asset.relic() ? 9 : 4;
        float width = asset == Asset.METEOR ? .60F : asset.relic() ? .21F : .24F;
        PhotonSkillVfx.trail(level, key, at, lifetime, width, texture);
    }
}
