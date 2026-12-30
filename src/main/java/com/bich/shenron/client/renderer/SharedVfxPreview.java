package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Dev-only gallery and diagnostics; the ordinary Director path owns the preview casts. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
final class SharedVfxPreview {
    private static final List<Slot> SLOTS = new ArrayList<>();
    private record Receipt(VfxDirector.Key key, long expires) {}
    private static final List<Receipt> RECEIPTS = new ArrayList<>();
    private static boolean debug;
    private static long sequence, lastTick = Long.MIN_VALUE;
    private static int draws, emitters;
    private static double millis;
    private static CovenantClientConfig.VisualQuality override;

    private static final class Slot {
        final ResourceLocation id;
        final VfxAttachment.World source;
        final Vec3 side;
        final long seed;
        long next;
        VfxDirector.Key active;

        Slot(ResourceLocation id, VfxAttachment.World source, Vec3 side, long seed, long next) {
            this.id = id;
            this.source = source;
            this.side = side;
            this.seed = seed;
            this.next = next;
        }
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        if (FMLEnvironment.production) return;
        var quality = Commands.literal("quality").then(Commands.literal("config").executes(ctx -> quality(null)));
        for (var value : CovenantClientConfig.VisualQuality.values()) {
            if (value != value.canonical()) continue;
            quality.then(Commands.literal(value.name().toLowerCase(Locale.ROOT)).executes(ctx -> quality(value)));
        }
        event.getDispatcher().register(Commands.literal("shenvfx").then(Commands.literal("shared")
                .then(Commands.literal("list").executes(ctx -> {
                    SharedVfx.ids().forEach(id -> message(id.toString()));
                    return SharedVfx.ids().size();
                }))
                .then(Commands.literal("preview").then(Commands.argument("effect", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> {
                            for (var id : SharedVfx.ids()) {
                                String name = id.getPath();
                                if (name.startsWith(builder.getRemaining())) builder.suggest(name);
                                else if (id.toString().startsWith(builder.getRemaining())) builder.suggest(id.toString());
                            }
                            return builder.buildFuture();
                        }).executes(ctx -> {
                            var requested = ResourceLocation.tryParse(StringArgumentType.getString(ctx, "effect"));
                            if (requested == null) return 0;
                            var id = requested.getPath().contains("/") ? requested : SharedVfx.id(requested.getPath());
                            if (!StringArgumentType.getString(ctx, "effect").contains(":") && requested.getPath().contains("/"))
                                id = SharedVfx.preset(requested.getPath());
                            if (!SharedVfx.ids().contains(id)) {
                                message("Unknown shared effect " + id);
                                return 0;
                            }
                            return start(List.of(id));
                        })))
                .then(Commands.literal("gallery").executes(ctx -> start(SharedVfx.ids().stream().filter(id -> id.getPath().startsWith("shared/")).toList())))
                .then(Commands.literal("stop").executes(ctx -> stop()))
                .then(Commands.literal("reload").executes(ctx -> {
                    stop();
                    Minecraft.getInstance().reloadResourcePacks().thenRun(() ->
                            message("Loaded " + SharedVfx.ids().size() + " shared effects"));
                    return 1;
                }))
                .then(Commands.literal("debug").executes(ctx -> {
                    debug = !debug;
                    message("Shared VFX debug " + (debug ? "on" : "off"));
                    return 1;
                }))
                .then(quality)));
    }

    static int start(List<ResourceLocation> ids) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ids.isEmpty()) return 0;
        // Bind before filling the scene, including commands issued on the first world tick.
        VfxDirector.bindPreview(mc.level);
        stop();
        var eye = mc.player.getEyePosition();
        var forward = mc.player.getLookAngle().multiply(1, 0, 1).normalize();
        if (forward.lengthSqr() < .01) forward = new Vec3(0, 0, 1);
        var side = new Vec3(forward.z, 0, -forward.x);
        float yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        boolean gallery = ids.size() > 1;
        int columns = 5;
        if (gallery) ids = ids.stream().sorted(java.util.Comparator.comparingInt(SharedVfxPreview::galleryRow)
                .thenComparing(ResourceLocation::getPath)).toList();
        for (int i = 0; i < ids.size(); i++) {
            int row = i / columns;
            double depth = gallery ? 14 + row * 2.4 : 8;
            double x = gallery ? (i % columns - 2) * depth * .265 : 0;
            var at = eye.add(forward.scale(depth)).add(side.scale(x)).add(0, gallery ? -.55 + row * 2.7 : -.8, 0);
            var def = VfxRegistry.get(ids.get(i));
            if (def == null || def.shared() == null) continue;
            var kind = def.shared().kind();
            var family = SharedVfx.family(ids.get(i));
            if (kind == SharedVfx.Kind.IMPACT || kind == SharedVfx.Kind.DEBRIS || kind == SharedVfx.Kind.SHOCKWAVE
                    || family == SharedVfx.Family.DECAL || family == SharedVfx.Family.SHOCKWAVE
                    || family == SharedVfx.Family.HEALING || family == SharedVfx.Family.TELEPORT) {
                var hit = floor(mc, at);
                if (hit.getType() == HitResult.Type.BLOCK) at = hit.getLocation().add(0, .07, 0);
            }
            SLOTS.add(new Slot(ids.get(i), new VfxAttachment.World(at, yaw), side, 0x5348454e524f4eL + i * 19,
                    mc.level.getGameTime() + (gallery ? (i % 5) * 5 : 0)));
        }
        message("Shared VFX preview · " + SLOTS.size() + " effects");
        return SLOTS.size();
    }

    private static int galleryRow(ResourceLocation id) {
        return switch (VfxRegistry.get(id).shared().kind()) {
            case BEAM, DEBRIS, IMPACT, LIGHTNING, SHOCKWAVE -> 0;
            case AERIAL_SLASH, CROSS_SLASH, RADIAL_SLASH, SLASH, AURA -> 1;
            case ORB -> 2;
            case PORTAL_RIM, PORTAL_SURFACE, RIFT, SMOKE, STREAM -> 3;
            case LIBRARY -> 4;
        };
    }

    private static net.minecraft.world.phys.BlockHitResult floor(Minecraft mc, Vec3 at) {
        return SharedVfxState.clip(mc.level, at.add(0, 1, 0), at.add(0, -24, 0));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (SLOTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        if (now == lastTick) return;
        lastTick = now;
        RECEIPTS.removeIf(receipt -> receipt.expires < now);
        for (var slot : SLOTS) {
            if (now < slot.next) continue;
            var definition = VfxRegistry.get(slot.id);
            if (definition == null || definition.shared() == null) continue;
            var key = new VfxDirector.Key(slot.id, mc.player.getUUID(), ++sequence);
            var options = SharedVfx.Options.DEFAULT;
            var at = slot.source.position();
            switch (definition.shared().kind()) {
                case STREAM, ORB -> options = options.withTarget(new VfxAttachment.World(
                        at.add(slot.side.scale(2.7)).add(0, .47, 0)));
                case BEAM, LIGHTNING, IMPACT, DEBRIS -> {
                    boolean directed = definition.shared().kind() == SharedVfx.Kind.BEAM
                            || definition.shared().kind() == SharedVfx.Kind.LIGHTNING;
                    var destination = directed ? at.add(slot.side.scale(2.8)) : at;
                    var hit = floor(mc, destination);
                    if (hit.getType() == HitResult.Type.BLOCK) {
                        options = options.withContact(new SharedVfx.Contact(hit.getLocation(),
                                Vec3.atLowerCornerOf(hit.getDirection().getNormal()), mc.level.getBlockState(hit.getBlockPos()), 1.4));
                    } else if (directed) options = options.withTarget(new VfxAttachment.World(destination));
                }
                default -> { }
            }
            VfxAttachment attachment = slot.source;
            var family = SharedVfx.family(slot.id);
            if (family == SharedVfx.Family.TRAIL)
                attachment = new VfxAttachment.Motion(slot.source, now, definition.duration(), slot.side.scale(4));
            if (family == SharedVfx.Family.BEAM || family == SharedVfx.Family.LIGHTNING) {
                double height = family == SharedVfx.Family.LIGHTNING ? -1.5 : .2;
                options = options.withTarget(new VfxAttachment.World(at.add(slot.side.scale(3)).add(0, height, 0)));
            }
            if (family == SharedVfx.Family.DIMENSIONAL_RIFT || family == SharedVfx.Family.TELEPORT)
                options = options.withDistortion(true);
            if (SharedVfx.update(mc.level, key, 0, now, slot.seed, attachment, options)) {
                slot.active = key;
                RECEIPTS.add(new Receipt(key, now + definition.duration() + 60));
                slot.next = now + definition.duration() + 12 + (slot.seed & 7);
            }
        }
    }

    static int stop() {
        var level = Minecraft.getInstance().level;
        for (var receipt : RECEIPTS) SharedVfx.stop(level, receipt.key, 1, 0);
        reset();
        return 1;
    }

    static void reset() {
        SLOTS.clear();
        RECEIPTS.clear();
        lastTick = Long.MIN_VALUE;
        draws = emitters = 0;
        millis = 0;
    }

    private static int quality(CovenantClientConfig.VisualQuality value) {
        override = value;
        message("Shared VFX quality · " + (value == null ? "client config" : value.name()));
        return 1;
    }

    static CovenantClientConfig.VisualQuality quality() {
        return (!SLOTS.isEmpty() && override != null ? override : CovenantClientConfig.VISUAL_QUALITY.get()).canonical();
    }

    static int segments() {
        if (CovenantClientConfig.REDUCED.get()) return 12;
        return switch (quality()) {
            case LOW -> 12;
            case MEDIUM, BALANCED -> 20;
            case HIGH, ULTRA, CINEMATIC -> 32;
        };
    }

    static boolean measuring() { return !SLOTS.isEmpty(); }
    static boolean markers(VfxDirector.Key key) {
        return debug && SLOTS.stream().anyMatch(slot -> key.equals(slot.active));
    }

    static void stats(int drawn, int vertices, long nanos) {
        draws = drawn;
        emitters = vertices;
        millis = nanos / 1_000_000.0;
    }

    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post event) {
        if (!debug || SLOTS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        var gfx = event.getGuiGraphics();
        gfx.drawString(mc.font, String.format(Locale.ROOT,
                "Shared VFX %s | %d/%d visible | %d emitters | %d reserved particles | %.2f ms/tick",
                quality(), draws, SLOTS.size(), emitters, PhotonRenderPolicy.liveParticles(), millis), 6, 6, 0xffededff);
    }

    private static void message(String text) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal(text));
    }

    private SharedVfxPreview() {}
}
