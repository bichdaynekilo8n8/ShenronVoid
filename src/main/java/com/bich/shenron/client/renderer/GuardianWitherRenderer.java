package com.bich.shenron.client.renderer;

import com.bich.shenron.client.model.GuardianRig;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.WitherSockets;
import com.bich.shenron.world.fracture.GuardianAwakening;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.WeakHashMap;

final class GuardianWitherRenderer extends MobRenderer<WitherBoss, GuardianRig<WitherBoss>> {
    private static final ResourceLocation BASE = GuardianModels.texture("wither", "wither.png");
    private static final ResourceLocation GLOW = GuardianModels.texture("wither", "wither_glow.png");
    private static final ResourceLocation ARMOR = GuardianModels.texture("wither", "wither_armour.png");
    private static final class HeadPose {
        long previous = -1, current = -1;
        double received;
        float blend;

        void sample(long packet, double time) {
            if (current != packet) {
                previous = current < 0 ? packet : current;
                current = packet;
                received = time;
            }
            blend = (float)Mth.clamp((time - received) / 3, 0, 1);
        }

        float yaw(int slot) {
            return Mth.rotLerp(GuardianAppearance.Heads.firing(current,slot) ? 1 : blend,
                    GuardianAppearance.Heads.headYaw(previous,slot), GuardianAppearance.Heads.headYaw(current,slot));
        }

        float pitch(int slot) {
            return Mth.lerp(GuardianAppearance.Heads.firing(current,slot) ? 1 : blend,
                    GuardianAppearance.Heads.headPitch(previous,slot), GuardianAppearance.Heads.headPitch(current,slot));
        }
    }

    // The Wither uses Mojang ModelParts rather than Gecko bones.
    private final net.minecraft.client.model.geom.ModelPart[] parts;
    private final WitherSocketPose socketPose = new WitherSocketPose();
    private final WeakHashMap<WitherBoss, WitherPose> framePoses = new WeakHashMap<>();
    private static final class WitherPose {
        final float[] channels;
        float lift;
        long frame = Long.MIN_VALUE;
        int generation;
        WitherPose(int count) { channels = new float[count * 9]; }
    }

    private final WeakHashMap<WitherBoss, HeadPose> poses = new WeakHashMap<>();
    private final WeakHashMap<WitherBoss, GuardianModels.Transition> transitions = new WeakHashMap<>();
    private static final ResourceLocation EXPLODE = GuardianModels.texture("wither", "wither_exploding.png");
    private static final ResourceLocation EYES = GuardianModels.id("textures/guardians/death_eyes.png");
    private final net.minecraft.world.item.ItemStack star = net.minecraft.world.item.Items.NETHER_STAR.getDefaultInstance();
    private static final String[] HEADS = {"mHead", "lHead", "rHead"};
    private final Vector3f socket = new Vector3f();
    private double formation = 1;

    GuardianWitherRenderer(EntityRendererProvider.Context context, GuardianRig.Loaded<WitherBoss> rig) {
        super(context, rig.base(), 1.0F);
        parts = model.root().getAllParts().toArray(net.minecraft.client.model.geom.ModelPart[]::new);
        addLayer(new RenderLayer<>(this) {
            @Override
            public void render(PoseStack pose, MultiBufferSource buffers, int light, WitherBoss boss,
                               float swing, float amount, float partial, float age, float yaw, float pitch) {
                if (boss.isInvisible()) return;
                if (ShaderPackState.shadowPass()) return;
                int overlay = boss.deathTime > 0 ? OverlayTexture.NO_OVERLAY : getOverlayCoords(boss, 0);
                if (GuardianModels.tracksMorph(boss, partial)) {
                    anchor(pose, boss, 0, "netherStar", partial);
                    for (int i = 0; i < HEADS.length; i++) anchor(pose, boss, i + 1, HEADS[i], partial);
                    anchor(pose, boss, 4, "tail", partial);
                    GuardianAwakeningVfx.aura(boss, pose, buffers, partial);
                }
                if (CinematicRenderPipeline.mainView() && DomainClient.owns(boss)) {
                    Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                    for (int i = 0; i < HEADS.length; i++)
                        DomainClient.head(boss, i, muzzle(pose, camera, HEADS[i]));
                }
                if (formation < 1) {
                    var mask = GuardianMorphMaterials.formingEdge(BASE, formation);
                    if (mask != null) model.renderToBuffer(pose, buffers.getBuffer(CinematicMaterials.glow(mask)),
                            CinematicMaterials.emissiveLight(), overlay, 0xffff5662);
                    return;
                }
                if (boss.deathTime < 199) {
                    pose.pushPose();
                    pose.translate(0, .1, .05);
                    model.transformBone(pose, model.bone("netherStar"));
                    pose.scale(-1, -1, 1);
                    Minecraft.getInstance().getItemRenderer().renderStatic(star, net.minecraft.world.item.ItemDisplayContext.GROUND,
                            light, OverlayTexture.NO_OVERLAY, pose, buffers, boss.level(), boss.getId());
                    pose.popPose();
                }
                if (boss.deathTime >= 90) {
                    model.renderToBuffer(pose, buffers.getBuffer(CinematicMaterials.glow(EXPLODE)),
                            CinematicMaterials.emissiveLight(), OverlayTexture.NO_OVERLAY,
                            ShenronVfxGeometry.color((boss.deathTime - 90 + partial) / 110, 0xffffff));
                }
                double elapsed = GuardianModels.age(boss, partial);
                double emission = GuardianCombatVfx.emission(boss, partial);
                if (elapsed < 95) {
                    pose.pushPose();
                    model.transformBone(pose, model.bone("heads"));
                    var eyes = buffers.getBuffer(CinematicMaterials.glow(EYES));
                    for (int i = 0; i < HEADS.length; i++) {
                        int start = i == 0 ? 76 : i == 1 ? 68 : 84;
                        double open = com.bich.shenron.world.fracture.FractureTimeline.smooth(elapsed, start, start + 4);
                        if (open > 0) model.bone(HEADS[i]).render(pose, eyes, CinematicMaterials.emissiveLight(), overlay,
                                ShenronVfxGeometry.color(open, 0xffe9da));
                    }
                    pose.popPose();
                }
                if (elapsed > 86) model.renderToBuffer(pose, buffers.getBuffer(CinematicMaterials.glow(GLOW)),
                        CinematicMaterials.emissiveLight(), overlay, ShenronVfxGeometry.color(
                                emission * com.bich.shenron.world.fracture.FractureTimeline.smooth(elapsed, 86, 95), 0xff7175));
                var cast = GuardianAppearance.combat(boss);
                if (boss.isAlive() && (cast.attack() == GuardianAttack.LASER || cast.attack() == GuardianAttack.BARRAGE
                        || cast.attack() == GuardianAttack.SKULLS || cast.attack() == GuardianAttack.POSSESSION
                        || cast.attack() == GuardianAttack.LIGHTNING || cast.attack().witherTechnique())
                        && CinematicRenderPipeline.mainView()) {
                    Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
                    GuardianCombatVfx.witherHeads(boss, cast.tick(), boss.level().getGameTime() + (double)partial,
                            muzzle(pose, camera, "lHead"), muzzle(pose, camera, "mHead"), muzzle(pose, camera, "rHead"));
                }
                if (boss.isPowered() && boss.isAlive()) {
                    rig.armor().copyPose(model);
                    rig.armor().renderToBuffer(pose, buffers.getBuffer(RenderType.energySwirl(ARMOR,
                            Mth.cos(age * 0.02F) * 3.0F % 1.0F, age * 0.01F % 1.0F)), light, OverlayTexture.NO_OVERLAY, 0xff808080);
                }
            }
        });
    }

    void form(WitherBoss boss, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        formation = GuardianAwakening.SOUL.formed(GuardianModels.age(boss, partial));
        try {
            render(boss, yaw, partial, pose, buffers, light);
        } finally {
            formation = 1;
        }
    }

    @Override protected boolean shouldShowName(WitherBoss boss) { return formation >= 1 && super.shouldShowName(boss); }

    private void anchor(PoseStack pose, WitherBoss boss, int slot, String bone, float partial) {
        pose.pushPose();
        model.transformBone(pose, model.bone(bone));
        GuardianModels.morphPoint(boss, partial, true, slot, pose, 0, slot == 1 ? -.24F : 0, slot == 0 ? -.24F : 0);
        pose.popPose();
    }

    private Vec3 muzzle(PoseStack pose, Vec3 camera, String bone) {
        pose.pushPose();
        try {
            model.transformBone(pose, model.bone(bone));
            pose.last().pose().transformPosition(0, WitherSockets.MOUTH_Y, WitherSockets.MOUTH_Z, socket);
            return camera.add(socket.x, socket.y, socket.z);
        } finally {
            pose.popPose();
        }
    }

    @Override
    public void render(WitherBoss boss, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        partial = com.bich.shenron.client.animation.FramePoseCache.partial(boss, partial);
        var snapshot = framePoses.computeIfAbsent(boss, ignored -> new WitherPose(parts.length));
        float[] data = snapshot.channels;
        int i = 0;
        if (snapshot.frame != CinematicRenderPipeline.frameId() || snapshot.generation != CinematicRenderPipeline.generation()) {
            snapshot.lift = compose(boss, partial);
            for (var part : parts) {
                data[i++] = part.x; data[i++] = part.y; data[i++] = part.z;
                data[i++] = part.xRot; data[i++] = part.yRot; data[i++] = part.zRot;
                data[i++] = part.xScale; data[i++] = part.yScale; data[i++] = part.zScale;
            }
            snapshot.frame = CinematicRenderPipeline.frameId();
            snapshot.generation = CinematicRenderPipeline.generation();
        } else {
            for (var part : parts) {
                part.setPos(data[i++], data[i++], data[i++]);
                part.setRotation(data[i++], data[i++], data[i++]);
                part.xScale = data[i++]; part.yScale = data[i++]; part.zScale = data[i++];
            }
        }
        pose.pushPose();
        try {
            pose.translate(0, .78 * snapshot.lift, 0);
            super.render(boss, yaw, partial, pose, buffers, light);
        } finally {
            pose.popPose();
        }
    }

    private float compose(WitherBoss boss, float partial) {
        long start = GuardianAppearance.started(boss);
        double now = boss.level().getGameTime() + (double)partial;
        var transition = transitions.computeIfAbsent(boss, ignored -> new GuardianModels.Transition());
        var cast = GuardianAppearance.combat(boss);
        String clip = boss.isDeadOrDying() ? "death" : now < GuardianAppearance.awakeningEnd(boss) ? "spawning"
                : switch (cast.attack()) {
                    case CHARGE, PHANTOM_RUSH -> "charge";
                    case BARRAGE, APOCALYPSE, SKULL_CONSTELLATION -> "barrage";
                    case STAGGER -> "stunned";
                    default -> "idle";
                };
        double origin = switch (clip) {
            case "death" -> now - boss.deathTime - partial;
            case "spawning" -> start;
            case "charge", "barrage", "stunned" -> cast.tick();
            default -> GuardianAppearance.awakeningEnd(boss);
        };
        transition.select(clip, now, origin);
        model.reset();
        transition.sample(now, (name, ticks, weight) -> {
            float frame = switch (name) {
                case "death" -> Math.min(ticks, model.duration(name));
                case "charge", "barrage" -> name.equals(clip) ? cast.witherCast().animation(ticks) : ticks;
                default -> ticks;
            };
            if (name.equals("charge") || name.equals("barrage") || name.equals("death"))
                model.sample("idle", (float)(now - start), weight);
            model.sample(name, frame, weight);
        });
        model.sample("constant", (float)(now - start), 1);
        if (!boss.isDeadOrDying() && now >= GuardianAppearance.awakeningEnd(boss)) {
            float lean = boss.walkAnimation.speed(partial) * 40 * Mth.DEG_TO_RAD;
            model.bone("body").xRot += lean;
            model.bone("wings").xRot -= lean;
            model.bone("tail").xRot -= lean * .45F;
            double age = now - cast.tick();
            var attack = cast.attack();
            if (attack == GuardianAttack.LASER || attack == GuardianAttack.LIGHTNING
                    || attack == GuardianAttack.PHASE || attack == GuardianAttack.SKULLS || attack.witherTechnique()) {
                var timing = cast.witherCast();
                double pre = com.bich.shenron.world.fracture.FractureTimeline.smooth(age, 0, Math.max(5, timing.windup()));
                double recovery = 1 - com.bich.shenron.world.fracture.FractureTimeline.smooth(age,
                        timing.activeEnd(), Math.max(timing.activeEnd() + 1, timing.duration()));
                float spread = (float)(pre * recovery * (attack == GuardianAttack.PHASE ? .51 : .24));
                model.bone("wings").xRot -= spread;
                model.bone("tail").xRot += spread * .37F;
            }
            if (attack == GuardianAttack.POSSESSION) {
                double t = cast.witherCast().animation(now - cast.tick());
                float opening = (float)(com.bich.shenron.world.fracture.FractureTimeline.smooth(t, 0, 18)
                        * (1 - com.bich.shenron.world.fracture.FractureTimeline.smooth(now - cast.tick(),
                        cast.witherCast().activeEnd(), cast.witherCast().duration())));
                model.bone("wings").xRot -= opening * .57f;
                model.bone("body").xRot -= opening * .16f;
            }
            if (cast.attack() == GuardianAttack.BARRAGE && GuardianAppearance.heads(boss) < 0) {
                for (var part : HEADS)
                    model.bone(part).xRot = model.bone(part).yRot = 0;
            } else aimHeads(boss, partial, 1);
        }
        double age = DomainClient.expansionAge(boss, partial);
        float lift = (float)(com.bich.shenron.world.fracture.FractureTimeline.smooth(age, 0, 92)
                * (1 - com.bich.shenron.world.fracture.FractureTimeline.smooth(age, 98, 129)));
        if (lift > 0) {
            float recoil = (float)Math.exp(-Math.abs(age - 98) * .28);
            for (String part : HEADS) model.bone(part).xRot += lift * (.16F - .55F * recoil);
            model.bone("wings").xRot -= .42F * lift;
        }
        return lift;
    }

    private void aimHeads(WitherBoss boss, float partial, float weight) {
        float bodyYaw = Mth.rotLerp(partial, boss.yBodyRotO, boss.yBodyRot);
        float radians = Mth.DEG_TO_RAD * weight;
        var main = model.bone("mHead");
        long packet = GuardianAppearance.heads(boss);
        var aim = poses.computeIfAbsent(boss, ignored -> new HeadPose());
        aim.sample(packet, boss.level().getGameTime() + (double)partial);
        var cast = GuardianAppearance.combat(boss);
        if (cast.attack() == GuardianAttack.LASER && cast.from().distanceToSqr(cast.to()) > .01) {
            var ray = cast.to().subtract(cast.from());
            main.yRot += Mth.wrapDegrees((float)Math.toDegrees(Math.atan2(-ray.x, ray.z)) - bodyYaw) * radians;
            main.xRot -= (float)Math.atan2(ray.y, ray.horizontalDistance()) * weight;
        } else if (packet >= 0 && cast.attack() != GuardianAttack.CHARGE) {
            main.yRot += Mth.wrapDegrees(aim.yaw(0) - bodyYaw) * radians;
            main.xRot += aim.pitch(0) * radians;
        } else {
            main.yRot += Mth.wrapDegrees(Mth.rotLerp(partial, boss.yHeadRotO, boss.yHeadRot) - bodyYaw) * radians;
            main.xRot += boss.getViewXRot(partial) * radians;
        }
        var left = model.bone("lHead");
        var right = model.bone("rHead");
        if (packet >= 0) {
            left.yRot += Mth.wrapDegrees(aim.yaw(1) - bodyYaw) * radians;
            left.xRot += aim.pitch(1) * radians;
            right.yRot += Mth.wrapDegrees(aim.yaw(2) - bodyYaw) * radians;
            right.xRot += aim.pitch(2) * radians;
        }
        if (packet >= 0 && cast.attack() != GuardianAttack.CHARGE && cast.attack() != GuardianAttack.STAGGER
                && cast.attack() != GuardianAttack.PHASE) socketPose.align(model);
        else model.bone("heads").xRot -= model.bone("body").xRot * weight;
    }

    @Override protected float getFlipDegrees(WitherBoss boss) { return 0; }
    @Override public ResourceLocation getTextureLocation(WitherBoss boss) {
        return GuardianMorphMaterials.forming(BASE, formation);
    }

    @Override
    protected void scale(WitherBoss boss, PoseStack pose, float partial) {
        pose.scale(WitherSockets.SCALE, WitherSockets.SCALE, WitherSockets.SCALE);
    }

    @Override
    public boolean shouldRender(WitherBoss boss, Frustum frustum, double x, double y, double z) {
        return super.shouldRender(boss, frustum, x, y, z) || GuardianModels.inFrustum(boss, frustum, x, y, z, 6);
    }
}
