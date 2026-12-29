package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.client.model.ShenronGeoModel;
import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.SovereignDomain;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoObjectRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;
import static com.bich.shenron.client.renderer.DomainClient.id;

/** Renders the authored geo bones, including the animated UV frames, without world entities. */
@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class DomainScene {
    private static final GeoObjectRenderer<ShenronBossEntity> BAKER = new GeoObjectRenderer<>(new ShenronGeoModel());
    private static final Material ABYSS = new Material("abyssal"), RUIN = new Material("destruction"),
            VOID = new Material("eternity"), SKY = new Material("starfield"), FLOW = new Material("accretion");
    private static final List<Site> SITES = new ArrayList<>();
    private static int gridX, gridZ, gridY, gridQuality;
    private static long refresh;
    private static double ceiling;
    private static final int CELL = 12;

    private record Material(ResourceLocation model, ResourceLocation texture, ResourceLocation animations) {
        RenderType layer() { return CinematicMaterials.glow(texture); }
        Material(String name) {
            this(id("geo/domain/" + name + ".geo.json"),
                    id("textures/domain/" + name + ".png"),
                    id("animations/domain/" + name + ".animation.json"));
        }
    }
    private record Site(Vec3 at, double seed, double size, boolean grounded, double fromCenter) {}

    static void clear() {
        SITES.clear();
        refresh = 0;
        ceiling = 0;
    }

    // Fixed world cells keep the scenery stationary as the player's render window moves.
    static void tick(ClientLevel level, DomainClient.View view, Vec3 player, long now) {
        int gx = Mth.floor(player.x / CELL), gz = Mth.floor(player.z / CELL), gy = Mth.floor(player.y / 8);
        int q = DomainClient.quality();
        if (now < refresh && gx == gridX && gz == gridZ && gy == gridY && q == gridQuality) return;
        refresh = now + 60;
        gridX = gx;
        gridZ = gz;
        gridY = gy;
        gridQuality = q;
        SITES.clear();
        var d = view.field();
        int reach = q + 1;
        long seed = d.owner().getMostSignificantBits();
        var random = RandomSource.create(seed);
        for (int x = gx - reach; x <= gx + reach; x++) {
            for (int z = gz - reach; z <= gz + reach; z++) {
                random.setSeed(seed ^ x * 341873128712L ^ z * 132897987541L);
                double px = x * CELL + 1 + random.nextDouble() * (CELL - 2);
                double pz = z * CELL + 1 + random.nextDouble() * (CELL - 2);
                if (!d.contains(px, pz)) continue;
                var pos = BlockPos.containing(px, gy * 8 + 7, pz);
                if (!level.hasChunkAt(pos)) continue;
                double shift = random.nextDouble();
                double size = .6 + .95 * random.nextDouble();
                var floor = surface(level, pos);
                boolean grounded = floor != null;
                double y = grounded ? floor.getY() + 1.034 : d.center().y + shift * 8;
                SITES.add(new Site(new Vec3(px, y, pz), shift, size, grounded,
                        Math.hypot(px - d.center().x, pz - d.center().z)));
            }
        }
        ceiling = switch (view.kind()) {
            case ABYSSAL -> 26;
            case DESTRUCTION -> 37;
            case ETERNITY -> 92;
        };
        var root = BlockPos.containing(d.center());
        if (view.kind() != RelicEnergy.ETERNITY && level.hasChunkAt(root)) {
            for (int i = 4; i <= ceiling; ++i) {
                var p = root.above(i);
                if (level.getBlockState(p).isSolidRender(level, p)) {
                    ceiling = Math.max(3.4, (i - .6) * .71);
                    break;
                }
            }
        }
    }

    private static BlockPos surface(ClientLevel level, BlockPos pos) {
        for (int k = 0; k < 17; ++k) {
            var p = pos.below(k);
            if (level.getBlockState(p).isSolidRender(level, p) && level.getBlockState(p.above()).isAir()) return p;
        }
        return null;
    }

    private final RenderLevelStageEvent event;
    private final DomainClient.View view;
    private final SovereignDomain d;
    private final Vec3 eye;
    private final PoseStack pose;
    private final MultiBufferSource.BufferSource buffers;
    private final int quality;
    private final double age, power, collapse, alpha, range;
    private final Material theme;
    private BakedGeoModel model;
    private VertexConsumer out;
    private AltarSigilRenderer.PoseBlend motion;
    private final AltarSigilRenderer.PoseBlend idle, shatter;

    private DomainScene(RenderLevelStageEvent event, DomainClient.View view, boolean sky) {
        this.event = event;
        this.view = view;
        this.d = view.field();
        this.quality = DomainClient.quality();
        eye = event.getCamera().getPosition();
        pose = sky ? new PoseStack() : event.getPoseStack();
        if (sky) pose.mulPose(event.getModelViewMatrix());
        buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        theme = switch (view.kind()) {
            case ABYSSAL -> ABYSS;
            case DESTRUCTION -> RUIN;
            case ETERNITY -> VOID;
        };
        age = view.age();
        power = view.power();
        collapse = view.collapse();
        alpha = view.intensity() * (.7 + .3 * CinematicMaterials.emission());
        range = Math.min(CovenantClientConfig.REALITY_RANGE.get(),
                16.0 * Minecraft.getInstance().options.getEffectiveRenderDistance() + 24);
        var clips = GeckoLibCache.getBakedAnimations().get(theme.animations);
        var loop = clips == null ? null : clips.getAnimation("animation.domain.idle");
        var fracture = clips == null || theme != RUIN || !view.ending() ? null
                : clips.getAnimation("animation.domain.shatter");
        idle = new AltarSigilRenderer.PoseBlend(AltarSigilRenderer.tracks(loop),
                age * (.74 + power * .46) % 120, Map.of(), 0, 0);
        shatter = fracture == null ? idle : new AltarSigilRenderer.PoseBlend(
                AltarSigilRenderer.tracks(fracture), Math.min(65, collapse * d.collapseTicks()), Map.of(), 0, 0);
        motion = idle;
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        boolean sky = CinematicRenderPipeline.sky(event);
        if (!CinematicRenderPipeline.mainView() || !sky && !CinematicRenderPipeline.translucent(event)) return;
        var v = DomainClient.view(event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (v == null || v.intensity() <= .002 || !DomainClient.visuals()
                || !PhenomenonPresentation.clearView(event.getCamera())
                || sky && v.kind() != RelicEnergy.ETERNITY) return;
        if (!sky) CinematicLights.fx(v.field().owner(), "domain", v.field().center(),
                v.kind() == RelicEnergy.ABYSSAL ? AbyssalVisuals.TEAL : v.kind().color(),
                v.intensity() * v.reveal() * (.34 + .12 * v.pulse()), 20);
        var scene = new DomainScene(event, v, sky);
        if (sky) scene.nebula();
        else scene.world();
    }

    private boolean bind(Material m) {
        model = GeckoLibCache.getBakedModels().get(m.model);
        if (model == null) return false;
        out = buffers.getBuffer(m.layer());
        return true;
    }

    private void nebula() {
        if (view.reveal() <= 0 || !bind(SKY)) return;
        try {
            double mix = view.reveal() * view.fade() * CinematicMaterials.atmosphere() * (ShaderPackState.active() ? .74 : 1);
            draw("sky", eye, 34, 34, 34, false, age * .00057, .76 * mix);
            if (quality >= 2) draw("sky", eye, 29, 29, 29, false, -age * .00089, .33 * mix);
        } finally {
            buffers.endBatch(SKY.layer());
        }
    }

    private boolean visible(Vec3 at, double extent) {
        if (at.distanceToSqr(eye) > (range + extent) * (range + extent)) return false;
        var box = new AABB(at, at).inflate(extent);
        return box.contains(eye) || event.getFrustum().isVisible(box);
    }

    private void world() {
        if (!bind(theme)) return;
        double appear = theme == VOID ? view.reveal() : smooth(age, d.releaseTick() + 9, d.expansionTicks() - 28);
        double height = (ceiling > 0 ? ceiling : 24) * (.66 + .34 * appear);
        Vec3 above = d.center().add(0, height + Math.sin(age * .035) * Math.min(height * .034, 1.8), 0);
        double size = Math.min(theme == VOID ? 36 : theme == RUIN ? 15 : 11, height * .44)
                * appear * (1 + .038 * view.pulse() * power);
        if (theme == VOID) size *= 1 - smooth(collapse, .12, .88);
        boolean show = size > .05 && visible(above, size * (theme == RUIN && view.ending() ? 3 : 1.6));
        try {
            double t = (age - d.releaseTick()) / (d.expansionTicks() * (d.energy().closed()?.85:1) - d.releaseTick());
            if (t > 0 && t < 1 && !view.ending()) {
                double radius = d.radius() * (d.energy().closed()?Math.sqrt(t):(1 - Math.pow(1 - t, 1.55)));
                if (visible(d.center(), radius + 4))
                    draw("tide", d.center().add(0, .08, 0), radius, 1, radius, false, .15 * t,
                            smooth(t, 0, .07) * (1 - smooth(t, .57, 1)) * .87);
            }
            if (theme == RUIN && age < d.releaseTick() && !view.ending()) {
                charge();
            }
            if (theme == VOID && view.beat() < 230 && !view.ending()) {
                var dragon = DomainClient.caster();
                var tear = dragon == null ? d.center().add(0, 5, 8)
                        : dragon.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false))
                                .subtract(dragon.getLookAngle().scale(8)).add(0, 4, 0);
                double open = smooth(view.beat(), 80, 155) * (1 - smooth(view.beat(), 166, 230));
                if (visible(tear, 20)) draw("rift", tear, 16 * open, 16, 1, true, -.27, open);
            }
            if (theme == VOID && appear > 0 && !view.ending()) {
                for (int i = 0; i < 2 + quality * 2; i++) {
                    double travel = (age * .0036 + i * .369) % 1;
                    double a = i * 2.4 + age * .001;
                    var meteor = d.center().add(69 * Math.cos(a) - 35 * travel, 90 - travel * 65, 69 * Math.sin(a) + 18 * travel);
                    if (!visible(meteor, 8)) continue;
                    double gain = .62 * appear * Math.sin(Math.PI * travel);
                    draw("spirit", meteor, 1.1, 6.7, 1, true, -.54, gain);
                    draw("relic", meteor.add(0, -2, 0), 1.4, 1.2, 1.4, false, age * .045, gain);
                }
            }
            if (show) {
                double blink = theme == ABYSS ? 1 - .79 * Math.pow(Math.max(0, Math.cos(age * .047)), 62) : 1;
                if (theme == ABYSS) blink *= 1 - smooth(collapse, .02, .54);
                motion = shatter;
                draw("crown", above, size, size * blink, size, true, theme == VOID ? -.16 : 0,
                        (theme == RUIN ? 1 - smooth(collapse, .28, .67) : view.fade()) * (.83 + .17 * power));
                motion = idle;
            }
            if (theme == VOID && appear > 0 && visible(above.lerp(d.center(), .5), height * .63)) {
                double width = (3.7 + power * 4.1) * (1 - smooth(collapse, 0, .83));
                draw("rift", above.lerp(d.center(), .5), width, height * .54, width,
                        false, age * .021, appear * .22 * view.fade());
                if (quality > 0) draw("rift", above.lerp(d.center(), .5), width, height * .53, width,
                        false, age * .021 + Math.PI / 2, appear * .18 * view.fade());
                for (int i = 0; i < 3 + quality; i++) {
                    double s = (age * .007 + i * .383) % 1;
                    var at = d.center().lerp(above, s);
                    draw("spirit", at, 2.4, 7, 1, true, 0, appear * view.fade() * Math.sin(s * Math.PI));
                }
            }
            for (var site : SITES) scenery(site);
            if (view.ending() && DomainClient.absorption() != null) {
                Vec3 target = DomainClient.absorption();
                if (visible(target, 4)) {
                    double weight = smooth(collapse, 0, .17) * (1 - smooth(collapse, .74, 1));
                    draw("spirit", target, 1.32, 1.32, 1, true, age * .06, weight * .79);
                    draw("relic", target.add(0, -.28, 0), .33, .33, .33, false, age * .14, weight);
                }
            }
        } finally {
            buffers.endBatch(theme.layer());
        }
        if (show && theme == VOID && bind(FLOW)) {
            try {
                int frame = (int)(age * (.32 + .21 * power)) & 15;
                draw("frame_" + frame, above, size, size, size, true, -.16, view.fade());
            } finally {
                buffers.endBatch(FLOW.layer());
            }
        }
    }

    private void charge() {
        var wither = DomainClient.caster();
        Vec3 focus = wither == null ? d.center().add(0, 2.65, 0) :
                wither.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(false)).add(0, 2.65, 0);
        if (!visible(focus, 12)) return;
        // Pull the local obsidian debris into the charging body, retaining the fixed field origin.
        for (var site : SITES) {
            if (site.at.distanceToSqr(focus) > 21 * 21) continue;
            int slot=Math.clamp((int)(site.seed*3),0,2);
            double t = smooth(age, 1 + 12 * slot + 13 * site.seed, d.releaseTick());
            Vec3 lift = site.at.add(0, 1.4 + site.seed, 0);
            Vec3 at = lift.lerp(DomainClient.muzzle(slot,focus), t).add(0, 3.1 * Math.sin(t * Math.PI), 0);
            double scale = .92 * site.size * (1 - .8 * t);
            draw("relic", at, scale, scale, scale, false, age * .12 + site.seed,
                    smooth(t, 0, .15) * (1 - smooth(t, .92, 1)));
        }
        for(int slot=0;slot<3;slot++) {
            double flare=smooth(age,6+slot*12,d.releaseTick());
            draw("spirit",DomainClient.muzzle(slot,focus),.65+flare,.65+flare,1,true,age*.025,.72*flare);
        }
    }

    private void scenery(Site s) {
        double distance = Math.sqrt(eye.distanceToSqr(s.at));
        double far = Math.min(range, CELL * (quality + 1));
        if (distance >= far || !visible(s.at.add(0, 4, 0), 13)) return;
        double progress = (age - d.releaseTick()) / (d.expansionTicks() - d.releaseTick());
        double arrival = progress - .68 * s.fromCenter / d.radius();
        double rise = smooth(arrival, -.02, .21);
        double proximity = 1 - smooth(distance, far * .69, far);
        double opacity = proximity * rise * (.72 + power * .26);
        if (opacity < .006) return;
        double spin = s.seed * 29 + age * (.011 + .014 * s.seed);
        double hover = .58 * Math.sin(spin * 2.23);
        double size = s.size * (.77 + .23 * power);
        double dissipate = 1 - smooth(collapse, .08 + .22 * s.seed, .87);
        if (s.grounded && distance < far * .91) {
            double spread = (1.6 + size * .8) * rise;
            draw("ground", s.at, spread, 1, spread, false, s.seed * 13,
                    opacity * dissipate * (.49 + .15 * view.pulse()));
        }
        if (theme == ABYSS) {
            if (s.grounded && s.seed < .47 + .17 * power) {
                draw("relic", s.at, size * dissipate, size * rise * dissipate, size * dissipate,
                        false, s.seed * 16, opacity * dissipate);
            }
            double up = (age * .007 + s.seed) % 1;
            Vec3 soul = s.at.add(Math.sin(spin) * .71, .56 + 3.8 * up + collapse * 9, Math.cos(spin));
            draw("spirit", soul, .61 * size, .85 * size, 1, true, .15 * hover,
                    opacity * Math.sin(Math.PI * up) * view.fade());
        } else if (theme == RUIN) {
            double altitude = (2.8 + 6 * s.seed + hover) * rise * (1 - smooth(collapse, .12, .81));
            draw("relic", s.at.add(0, altitude, 0), size, size, size, false, spin, opacity * dissipate);
            if (s.grounded) {
                double burn = .84 + .17 * Math.sin(age * .25 + spin);
                draw("spirit", s.at.add(0, .6 * burn, 0), size, 1.72 * burn, 1, true, 0,
                        opacity * view.fade());
            }
            if (s.seed < .38 && quality > 0)
                draw("spirit", s.at.add(1, 1.72 + hover + collapse * 5, 1), .5, .78, 1, true, .45, opacity * .62);
        } else {
            double weight = (age * .0038 + s.seed) % 1;
            var at = s.at.add(hover * 1.6, 1 + 11 * weight, Math.sin(spin));
            var pull = at.lerp(d.center().add(0, 92, 0), smooth(collapse, .24, 1) * .39);
            double gain = opacity * Math.sin(weight * Math.PI) * view.fade();
            draw("relic", pull, size * dissipate, size * 1.5, size, false, spin, gain);
            if (s.seed < .21 + .12 * power && quality > 0)
                draw("rift", s.at.add(0, 4 + hover, 0), size * dissipate, 3.8 * size, 1, true,
                        s.seed * 3 - .35, opacity * .53 * dissipate);
        }
    }

    private void draw(String part, Vec3 at, double sx, double sy, double sz, boolean faceCamera,
                      double rotation, double opacity) {
        int a = Math.clamp((int)(255 * alpha * opacity), 0, 255);
        if (a < 2 || sx < .001 || sy < .001 || sz < .001) return;
        var root = model.getBone(part).orElse(null);
        if (root == null) return;
        pose.pushPose();
        try {
            pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
            if (faceCamera) pose.mulPose(event.getCamera().rotation());
            pose.mulPose((faceCamera ? Axis.ZP : Axis.YP).rotation((float)rotation));
            pose.scale((float)sx, (float)sy, (float)sz);
            int tint = theme != ABYSS ? 0xffffff : switch (part) {
                case "spirit" -> AbyssalVisuals.CORE;
                case "ground", "tide" -> 0x77e9ca;
                case "crown" -> 0x93dcf3;
                default -> 0xbbccc8;
            };
            bone(root,a << 24 | tint);
        } finally {
            pose.popPose();
        }
    }

    private void bone(GeoBone bone, int tint) {
        pose.pushPose();
        try {
            motion.transform(pose, bone, false);
            for (var cube : bone.getCubes()) {
                pose.pushPose();
                try {
                    BAKER.renderCube(pose, cube, out, CinematicMaterials.emissiveLight(), OverlayTexture.NO_OVERLAY, tint);
                } finally {
                    pose.popPose();
                }
            }
            for (var child : bone.getChildBones()) bone(child, tint);
        } finally {
            pose.popPose();
        }
    }
}
