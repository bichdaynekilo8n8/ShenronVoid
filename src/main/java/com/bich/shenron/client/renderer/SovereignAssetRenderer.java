package com.bich.shenron.client.renderer;

import com.bich.shenron.world.ChunkAvailability;
import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.renderer.SkillMeshes.Asset;
import com.bich.shenron.client.renderer.SkillMeshes.Priority;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Draws asset-backed effects once per main frame. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class SovereignAssetRenderer {
    private record Key(Asset asset, Object owner) {}
    record TextureRegion(float u, float v, float width, float height) {}
    private record Draw(Asset asset, Vec3 at, Vec3 axis, float x, float y, float z, int alpha, double age,
                        Priority priority, boolean surface, double distance, Quaternionf rotation, TextureRegion region) {
        boolean opaque() { return (asset.solid() || asset == Asset.GATEWAY_ABYSS_SURFACE) && alpha >= 249; }
    }
    private record Materials(RenderType solid, RenderType glow, RenderType lit) {}
    record Corner(float x, float y, float z, float u, float v, float nx, float ny, float nz) {}
    record Mesh(List<Corner> triangles, double radius) {}

    private static final Map<Key, Draw> FRAME = new LinkedHashMap<>();
    private static final List<Draw> ORDERED = new ArrayList<>();
    private static final Map<Asset, Materials> MATERIALS = new EnumMap<>(Asset.class);
    private static final Quaternionf ROTATION = new Quaternionf();
    private static volatile Map<String, Mesh> meshes = Map.of();
    private static volatile Map<String, RelicMaterialAtlas> relicAtlases = Map.of();
    private static ByteBufferBuilder storage;
    private static ClientLevel world;
    private static long gatewayDraws;

    private SovereignAssetRenderer() {}

    static boolean submit(Asset asset, Object owner, Vec3 at, Vec3 direction, double x, double y, double z,
                       double opacity, double age, Priority priority, boolean surface, double distance) {
        var axis = direction.lengthSqr() > 1e-8 ? direction.normalize()
                : surface ? SkillMeshes.UP : SkillMeshes.FORWARD;
        return enqueue(owner, new Draw(asset, at, axis, scale(x), scale(y), scale(z), alpha(opacity),
                age, priority, surface, distance, null, null));
    }

    static void submitRotated(Asset asset, Object owner, Vec3 at, Quaternionfc rotation, double opacity,
                              Priority priority, double distance) {
        submitRotated(asset, owner, at, rotation, 1, 1, 1, opacity, priority, distance);
    }

    static void submitRotated(Asset asset, Object owner, Vec3 at, Quaternionfc rotation, double x, double y, double z,
                              double opacity, Priority priority, double distance) {
        submitRotated(asset, owner, at, rotation, x, y, z, opacity, 0, priority, distance);
    }

    static void submitRotated(Asset asset, Object owner, Vec3 at, Quaternionfc rotation, double x, double y, double z,
                              double opacity, double age, Priority priority, double distance) {
        enqueue(owner, new Draw(asset, at, null, scale(x), scale(y), scale(z), alpha(opacity),
                age, priority, false, distance, new Quaternionf(rotation), null));
    }

    static void groundDecal(Asset asset, Object owner, Vec3 point, double width, double depth, double opacity,
                            Priority priority, double distance, TextureRegion region) {
        enqueue(owner, new Draw(asset, point, SkillMeshes.FORWARD, scale(width), 1, scale(depth),
                alpha(opacity), 0, priority, false, distance, null, region));
    }

    private static boolean enqueue(Object owner, Draw draw) {
        if (!CinematicRenderPipeline.mainView() || !meshes.containsKey(draw.asset.meshPath())) return false;
        Asset asset = draw.asset;
        Priority priority = draw.priority;
        var key = new Key(asset, owner);
        if (!FRAME.containsKey(key) && FRAME.size() >= ShenronVisualBudget.skillLimit(priority)) {
            var candidates = FRAME.values().iterator();
            boolean evicted = false;
            while (candidates.hasNext()) {
                if (candidates.next().priority.compareTo(priority) >= 0) continue;
                candidates.remove();
                evicted = true;
                break;
            }
            if (!evicted) return false;
        }
        FRAME.put(key, draw);
        return true;
    }

    private static float scale(double value) { return (float) Math.min(4096, value); }
    private static int alpha(double opacity) { return (int) Math.round(255 * Math.clamp(opacity, 0, 1)); }

    static void stop(Asset asset, Object key) { FRAME.remove(new Key(asset, key)); }

    @SubscribeEvent
    public static void beforeFrame(RenderFrameEvent.Pre event) {
        var level = Minecraft.getInstance().level;
        if (world != level) release();
        world = level;
        FRAME.clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        boolean opaque = CinematicRenderPipeline.opaque(event);
        if ((!opaque && !CinematicRenderPipeline.translucent(event)) || world != Minecraft.getInstance().level
                || FRAME.isEmpty()) return;
        if (opaque) FRAME.values().stream().filter(SovereignAssetRenderer::gatewayDepth).forEach(ORDERED::add);
        else ORDERED.addAll(FRAME.values());
        if (ORDERED.isEmpty()) return;
        var camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        boolean pack = ShaderPackState.active();
        if (storage == null) storage = new ByteBufferBuilder(65536);
        var batch = MultiBufferSource.immediate(storage);

        // Write opaque depth before transparent layers, then composite distant transparent draws first.
        ORDERED.sort(Comparator.comparing(Draw::opaque).reversed().thenComparing(
                Comparator.comparingDouble(Draw::distance).reversed()));
        try {
            for (var draw : ORDERED) {
                var mesh = meshes.get(draw.asset.meshPath());
                if (mesh == null) continue;
                double radius = mesh.radius * Math.max(draw.x, Math.max(draw.y, draw.z));
                if (event.getFrustum() != null && draw.distance > radius
                        && !event.getFrustum().isVisible(new AABB(draw.at, draw.at).inflate(radius))) continue;
                var material = MATERIALS.computeIfAbsent(draw.asset, SovereignAssetRenderer::material);
                var type = draw.opaque() ? material.solid : pack || draw.asset.solid()
                        || draw.asset == Asset.GATEWAY_WIND || draw.asset == Asset.GATEWAY_CLOUD
                        || draw.asset == Asset.PUNISHMENT_STORM || draw.asset == Asset.PUNISHMENT_SMOKE
                        ? material.lit : material.glow;
                pose.pushPose();
                try {
                    var relative = draw.at.subtract(camera);
                    pose.translate(relative.x, relative.y, relative.z);
                    if (draw.rotation != null) pose.mulPose(draw.rotation);
                    else pose.mulPose(ROTATION.identity().rotationTo(0, draw.surface ? 1 : 0, draw.surface ? 0 : 1,
                                (float) draw.axis.x, (float) draw.axis.y, (float) draw.axis.z));
                    pose.scale(draw.x, draw.y, draw.z);
                    emit(batch.getBuffer(type), pose.last(), mesh, draw);
                    if (draw.asset.gateway()) gatewayDraws++;
                } finally {
                    pose.popPose();
                }
            }
            batch.endBatch();
        } catch (RuntimeException | Error ex) {
            release();
            throw ex;
        } finally {
            ORDERED.clear();
            if (opaque) FRAME.values().removeIf(SovereignAssetRenderer::gatewayDepth);
            else FRAME.clear();
        }
    }

    // Fabulous renders particles to another target. Keep the aperture's opaque depth on the world target.
    private static boolean gatewayDepth(Draw draw) {
        return draw.asset == Asset.GATEWAY_ABYSS_SURFACE && draw.opaque();
    }

    private static void emit(VertexConsumer out, PoseStack.Pose pose, Mesh mesh, Draw draw) {
        int tint = draw.alpha << 24 | 0xFFFFFF;
        int light;
        if (draw.asset.solid()) {
            var pos = net.minecraft.core.BlockPos.containing(draw.at);
            light = ChunkAvailability.hasChunk(world, pos) ? net.minecraft.client.renderer.LevelRenderer.getLightColor(world, pos)
                    : CinematicMaterials.Profile.SURFACE.light();
        } else {
            light = switch (draw.asset) {
                case PUNISHMENT_STORM, PUNISHMENT_SMOKE, GATEWAY_WIND, GATEWAY_CLOUD -> CinematicMaterials.Profile.CLOUD.light();
                case GATEWAY_ABYSS_SURFACE, GATEWAY_RIM, PUNISHMENT_LANCE, PUNISHMENT_BOLT, PUNISHMENT_SEAL, PUNISHMENT_CONDEMN -> net.minecraft.client.renderer.LightTexture.FULL_BRIGHT;
                case GATEWAY_NEBULA_SURFACE, GATEWAY_ISLANDS, GATEWAY_GROUND -> CinematicMaterials.Profile.FLOW.light();
                default -> CinematicMaterials.emissiveLight();
            };
        }
        var atlas = draw.asset.relic() ? relicAtlases.get(draw.asset.texturePath()) : null;
        int frame = atlas != null ? atlas.frame(draw.age) : SkillMeshes.atlasFrame(draw.age);
        for (var corner : mesh.triangles) {
            var region = draw.region;
            float localU = region == null ? corner.u : region.u + corner.u * region.width;
            float v = region == null ? corner.v : region.v + corner.v * region.height;
            float u = atlas != null ? atlas.u(localU,frame)
                    : draw.asset.flipbook() && !draw.asset.relic() ? (localU * .992F + .004F + frame) * .25F : localU;
            if (atlas != null) v = atlas.v(v);
            out.addVertex(pose, corner.x, corner.y, corner.z).setColor(tint).setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, corner.nx, corner.ny, corner.nz);
        }
    }

    private static Materials material(Asset asset) {
        var texture = id(asset.texturePath());
        var mode = VertexFormat.Mode.TRIANGLES;
        return new Materials(CinematicRenderPipeline.mesh("sovereign_opaque", texture, mode, false, true),
                CinematicRenderPipeline.mesh("sovereign_emissive", texture, mode, true, false),
                CinematicRenderPipeline.mesh("sovereign_lit", texture, mode, false, false));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        release();
        world = null;
    }

    private static void release() {
        FRAME.clear();
        ORDERED.clear();
        if (storage != null) {
            storage.close();
            storage = null;
        }
    }

    @EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
    public static final class Reload {
        @SubscribeEvent
        public static void register(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((ResourceManagerReloadListener) SovereignAssetRenderer::reload);
        }
    }

    private static void reload(ResourceManager resources) {
        release();
        MATERIALS.clear();
        Map<String, Optional<Mesh>> seen = new HashMap<>();
        for (Asset asset : Asset.values()) seen.computeIfAbsent(asset.meshPath(), name -> load(resources, name));
        for (String path : CosmicSky.MODELS) seen.computeIfAbsent(path, name -> load(resources, name));
        Map<String, Mesh> loaded = new HashMap<>();
        seen.forEach((id, mesh) -> mesh.ifPresent(value -> loaded.put(id, value)));
        meshes = Map.copyOf(loaded);
        relicAtlases = RelicMaterialAtlas.read(resources);
    }

    static List<Corner> corners(String path) {
        var mesh = meshes.get(path);
        return mesh == null ? List.of() : mesh.triangles();
    }

    private static Optional<Mesh> load(ResourceManager resources, String model) {
        var location = id(model);
        try (var reader = resources.openAsReader(location)) {
            return Optional.of(readMesh(reader));
        } catch (IOException | IllegalArgumentException ex) {
            ShenronMod.LOGGER.error("Could not load Sovereign effect mesh {}", location, ex);
            return Optional.empty();
        }
    }

    static Mesh readMesh(Reader source) throws IOException {
        var reader = new BufferedReader(source);
        List<Vec3> vertices = new ArrayList<>();
        List<float[]> textures = new ArrayList<>();
        List<Corner> corners = new ArrayList<>();
        double radiusSquared = 0;
        for (String line; (line = reader.readLine()) != null;) {
            String[] fields = line.strip().split("\\s+");
            switch (fields[0]) {
                case "v" -> {
                    if (fields.length < 4) throw new IOException("Incomplete model vertex");
                    var point = new Vec3(finite(fields[1]), finite(fields[2]), finite(fields[3]));
                    radiusSquared = Math.max(radiusSquared, point.lengthSqr());
                    vertices.add(point);
                }
                case "vt" -> {
                    if (fields.length < 3) throw new IOException("Incomplete texture vertex");
                    textures.add(new float[]{finite(fields[1]), 1 - finite(fields[2])});
                }
                case "f" -> appendFace(fields, vertices, textures, corners);
                default -> { /* Materials and names are declared by the VFX preset. */ }
            }
        }
        if (corners.isEmpty() || radiusSquared <= 0) throw new IOException("Empty effect mesh");
        return new Mesh(List.copyOf(corners), Math.sqrt(radiusSquared));
    }

    private static void appendFace(String[] fields, List<Vec3> vertices, List<float[]> textures, List<Corner> out)
            throws IOException {
        if (fields.length < 4) throw new IOException("Incomplete model face");
        var points = new Vec3[fields.length - 1];
        var uv = new float[fields.length - 1][];
        for (int i = 0; i < points.length; i++) {
            String[] index = fields[i + 1].split("/", -1);
            if (index.length < 2 || index[1].isEmpty()) throw new IOException("Face has no texture vertex");
            points[i] = vertices.get(index(index[0], vertices.size()));
            uv[i] = textures.get(index(index[1], textures.size()));
        }
        for (int i = 1; i < points.length - 1; i++) {
            Vec3 normal = points[i].subtract(points[0]).cross(points[i + 1].subtract(points[0])).normalize();
            if (normal.lengthSqr() < 1e-8) continue;
            out.add(corner(points[0], uv[0], normal));
            out.add(corner(points[i], uv[i], normal));
            out.add(corner(points[i + 1], uv[i + 1], normal));
        }
    }

    private static Corner corner(Vec3 at, float[] uv, Vec3 normal) {
        return new Corner((float) at.x, (float) at.y, (float) at.z, uv[0], uv[1],
                (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static int index(String value, int count) throws IOException {
        int raw = Integer.parseInt(value);
        int index = raw < 0 ? count + raw : raw - 1;
        if (index < 0 || index >= count) throw new IOException("Invalid OBJ face index " + raw);
        return index;
    }

    private static float finite(String value) throws IOException {
        float number = Float.parseFloat(value);
        if (!Float.isFinite(number)) throw new IOException("Non-finite model vertex");
        return number;
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, path); }
}
