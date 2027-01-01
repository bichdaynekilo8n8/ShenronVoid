package com.bich.shenron.reborn.client.render;

import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.CinematicMaterials;
import com.bich.shenron.client.renderer.GuardianModels;
import com.bich.shenron.client.renderer.GuardianAwakeningVfx;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAwakening;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;
import com.bich.shenron.reborn.monster.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.util.WeakHashMap;
import com.bich.shenron.reborn.BetterEnderDragon;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import software.bernie.geckolib.cache.GeckoLibCache;
import com.bich.shenron.reborn.client.render.DragonMotion.Clip;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.*;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.RenderUtil;

public final class DragonRenderer extends GeoReplacedEntityRenderer<EnderDragon, DragonRenderer.Visual> {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("betterenderdragon", "better_ender_dragon");
    private static final ResourceLocation GLOW = ID.withPath("textures/entity/better_ender_dragon_glowmask.png");
    private static final ResourceLocation VEINS = ID.withPath("textures/entity/rebirth_veins.png");
    private static final ResourceLocation GEOMETRY = ID.withPath("geo/entity/better_ender_dragon.geo.json");
    private static final ResourceLocation CLIPS = ID.withPath("animations/entity/better_ender_dragon.animation.json");
    private boolean sockets, showVeins, veinsPass;
    private double elapsed;
    private final Matrix4f rootInverse = new Matrix4f();
    private final Matrix4f local = new Matrix4f();
    public enum Socket { MOUTH, JAW, CRYSTAL, CHEST, TAIL, LEFT_WING, RIGHT_WING, TAIL_MID }
    private final Vector3f point = new Vector3f();
    private final Vec3[] effectPoints = new Vec3[Socket.values().length];
    private boolean captureEffects;
    private static final WeakHashMap<EnderDragon, Track> TRACKS = new WeakHashMap<>();


    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), new Visual());
        shadowRadius = .5F;
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override public void render(PoseStack stack, Visual visual, BakedGeoModel model, RenderType base,
                    MultiBufferSource buffers, VertexConsumer out, float partial, int light, int overlay) {
                EnderDragon dragon = visual.entity;
                if (ShaderPackState.shadowPass() || dragon.isInvisible()) return;
                double power = GuardianAwakeningVfx.emission(dragon, partial);
                double reveal = smooth(elapsed, 79, 86);
                if (reveal > 0) {
                    RenderType type = CinematicMaterials.glow(GLOW);
                    int alpha = (int)(255 * fade(dragon, partial) * reveal * Math.max(.45, power));
                    getRenderer().reRender(model, stack, buffers, visual, type, buffers.getBuffer(type), partial,
                            CinematicMaterials.emissiveLight(), overlay, alpha << 24 | 0xffeaff);
                }
                if (showVeins && elapsed >= 43 && power > 0 && GuardianAwakeningVfx.detail(dragon)) {
                    var veins = CinematicMaterials.glow(VEINS);
                    veinsPass = true;
                    try {
                        getRenderer().reRender(model, stack, buffers, visual, veins, buffers.getBuffer(veins), partial,
                                CinematicMaterials.emissiveLight(), overlay, (int)(255 * power) << 24 | 0xffffff);
                    } finally {
                        veinsPass = false;
                    }
                }
            }
        });
    }

    /** Use the same server timestamp and clip duration for the model and the boss HUD. */
    public static BEDState activeAction(EnderDragon dragon, long now) {
        var state = dragon.getExistingDataOrNull(BEDAttachments.STATE);
        Clip clip = state == null ? null : Clip.ACTIONS.get(state.action());
        return clip != null && state.playing(clip.key, now, (long)clip.ticks) ? state : null;
    }

    public static boolean guardianVisual(EnderDragon dragon) { return GuardianModels.showDragon(dragon); }

    public static BEDState visualAction(EnderDragon dragon) {
        var value = TRACKS.get(dragon);
        if (value == null || value.motion.action == null || dragon.level().getGameTime() - value.motion.tick > 2)
            return activeAction(dragon, dragon.level().getGameTime());
        return new BEDState(value.motion.action.key, value.motion.start);
    }

    public static Vec3 visualSocket(EnderDragon dragon, Socket socket) {
        var value = TRACKS.get(dragon);
        if (value == null || value.socketTick < 0 || dragon.level().getGameTime() - value.socketTick > 2) return null;
        var sample = value.currentSockets[socket.ordinal()];
        return sample == null ? null : sample.add(dragon.position().subtract(value.origin));
    }

    public static double visualSpeed(EnderDragon dragon) {
        return dragon.position().distanceToSqr(new Vec3(dragon.xOld, dragon.yOld, dragon.zOld));
    }

    public static double projectileFlash(EnderDragon dragon, long now) {
        var value = TRACKS.get(dragon);
        return value == null ? 0 : Math.clamp((value.flashUntil - now + 1) / 3.0, 0, 1);
    }

    private static boolean sitting(EnderDragonPhase<?> p) {
        return p == EnderDragonPhase.SITTING_SCANNING || p == EnderDragonPhase.SITTING_ATTACKING || p == EnderDragonPhase.SITTING_FLAMING;
    }

    public static void resetFlight() { TRACKS.clear(); Model.mixer=null; }

    public static boolean ready() {
        return GeckoLibCache.getBakedModels().containsKey(GEOMETRY)
                && GeckoLibCache.getBakedAnimations().containsKey(CLIPS);
    }

    public static void tickFlight(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof EnderDragon d && d.level().isClientSide && GuardianModels.showDragon(d))
            track(d).update(d);
    }

    /** Actual spawn packets account for shortened salvos, cancellations and delayed delivery. */
    public static void onProjectile(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide || !(event.getEntity() instanceof PlasmaBolt bolt)
                || !(bolt.getOwner() instanceof EnderDragon dragon) || !BetterEnderDragon.visible(dragon)
                || bolt.distanceToSqr(dragon)>14*14) return;
        Track t=track(dragon);
        t.flashUntil=dragon.level().getGameTime()+2;
    }

    private static Track track(EnderDragon d) {
        return TRACKS.computeIfAbsent(d, ignored -> new Track());
    }

    private static final class Track {
        private final DragonMotion motion = new DragonMotion();
        private EnderDragonPhase<?> previous;
        private long socketTick = Long.MIN_VALUE;
        private final Vec3[] currentSockets = new Vec3[Socket.values().length];
        private Vec3 origin;
        private long lastFracas = Long.MIN_VALUE;
        private double x, y, z;
        private long flashUntil;

        void update(EnderDragon d) {
            long now=d.level().getGameTime();
            if (now==motion.tick) return;
            var phase=d.getPhaseManager().getCurrentPhase().getPhase();
            boolean ground=sitting(phase);
            boolean transition=DragonPhase2.inTransition(d) || DragonPhase3.inTransition(d);
            boolean jump=motion.tick==Long.MIN_VALUE || motion.tick+1!=now || d.distanceToSqr(x,y,z)>36;
            if (jump) {
                previous=null;
                x=d.getX(); y=d.getY(); z=d.getZ();
                motion.tick=Long.MIN_VALUE;
                motion.action=null;
                socketTick=Long.MIN_VALUE;
                lastFracas=Long.MIN_VALUE;
            }
            Clip next=motion.action;
            long start=motion.start;
            long spawn=GuardianAppearance.started(d);
            var state=activeAction(d,now);
            var sync=d.getExistingDataOrNull(BEDAttachments.STATE);
            if (d.isDeadOrDying() || d.dragonDeathTime>0) {
                // DYING also covers the flight back to the portal. The 200-tick clock starts at tickDeath.
                if(next!=Clip.DEATH || Math.abs(now-start-d.dragonDeathTime)>2)
                    start=now-Math.max(0,d.dragonDeathTime);
                next=Clip.DEATH;
            } else if (spawn>=0 && now>=spawn && now-spawn<GuardianAwakening.DURATION && MonsterKind.ENDER_DRAGON.spawnAnimation()) {
                next=Clip.SPAWN;
                start=spawn;
            } else if (state!=null) {
                next=Clip.ACTIONS.get(state.action());
                start=state.start();
                if (next==Clip.FRACAS) lastFracas=now;
            } else {
                if (next!=null && (now<start || now-start>=next.ticks || next==Clip.DEATH
                        || sync!=null && sync.action().isEmpty() && sync.start()>=start && next.ordinal()>=Clip.BITE.ordinal()))
                    next=null;
                if (previous!=null && previous!=phase) {
                    Clip fallback=phase==EnderDragonPhase.TAKEOFF ? Clip.TAKEOFF
                            : phase==EnderDragonPhase.SITTING_ATTACKING ? Clip.ROAR
                            : phase==EnderDragonPhase.SITTING_FLAMING ? Clip.BREATH
                            : ground && !sitting(previous) && lastFracas<now-3 ? Clip.LAND : null;
                    if (fallback!=null) { next=fallback; start=now; }
                }
            }
            motion.action(next,start,now);
            var cue=d.getExistingDataOrNull(BEDAttachments.FLIGHT);
            if (cue==null || transition || next==Clip.SPAWN || next==Clip.DEATH) cue=FlightCue.NONE;
            var target=cue.target()==0 ? null : d.level().getEntity(cue.target());
            double bearing=0,elevation=0;
            if (target!=null && target.isAlive()) {
                double dx=target.getX()-d.getX(),dz=target.getZ()-d.getZ();
                bearing=DragonMotion.wrap(Math.toDegrees(Math.atan2(dx,-dz))-d.getYRot());
                elevation=FlightPose.elevation(d,target);
            }
            motion.step(now,d.getX()-x,d.getY()-y,d.getZ()-z,d.getYRot(),bearing,elevation,ground,
                    phase==EnderDragonPhase.HOVERING || transition,
                    phase==EnderDragonPhase.LANDING || phase==EnderDragonPhase.LANDING_APPROACH
                            || next==Clip.FRACAS && now-start>=18,cue.maneuver(),
                    Boolean.TRUE.equals(d.getExistingDataOrNull(BEDAttachments.FLYING)) ? FlightPose.sample(d)
                            : new FlightPose(d.getYRot(),0,(float)Math.clamp(bearing,-34,34),0,0));
            if(Model.mixer!=null && !motion.terrain.ready()) Model.mixer.bind(motion.terrain);
            var camera=net.minecraft.client.Minecraft.getInstance().getCameraEntity();
            motion.terrain.sample(d,motion,ground,phase==EnderDragonPhase.LANDING || next==Clip.FRACAS,
                    camera==null?0:camera.distanceToSqr(d));
            x=d.getX(); y=d.getY(); z=d.getZ();
            previous=phase;
            if(Model.mixer!=null) Model.mixer.advance(motion);
        }
    }

    static final class Visual implements GeoReplacedEntity {
        private EnderDragon entity;
        private Track track;
        private final WeakHashMap<EnderDragon, AnimatableManager<Visual>> managers = new WeakHashMap<>();
        private final AnimatableInstanceCache cache = new AnimatableInstanceCache(this) {
            @Override @SuppressWarnings("unchecked")
            public <T extends GeoAnimatable> AnimatableManager<T> getManagerForId(long id) {
                return (AnimatableManager<T>)managers.computeIfAbsent(entity, e -> new AnimatableManager<>(Visual.this));
            }
        };
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
        @Override public EntityType<?> getReplacingEntityType() { return EntityType.ENDER_DRAGON; }
        @Override public double getTick(Object e) { return ((Entity)e).level().getGameTime(); }
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            // Model.handleAnimations owns the complete pose, including action channels.
            // Registering Gecko's default reset controller would introduce a second writer.
        }
    }

    private static final class Model extends DefaultedEntityGeoModel<Visual> {
        private static DragonPose mixer;

        Model() { super(ID); }

        private final com.bich.shenron.client.animation.FramePoseCache poses = new com.bich.shenron.client.animation.FramePoseCache();

        @Override public void handleAnimations(Visual visual, long id, AnimationState<Visual> state, float partial) {
            var geometry=getBakedModel(getModelResource(visual));
            var animations=GeckoLibCache.getBakedAnimations().get(CLIPS);
            if (animations == null) return;
            if (mixer==null || mixer.geometry!=geometry || mixer.animations!=animations) {
                mixer=new DragonPose(geometry,animations);
                for(Track t:TRACKS.values()) {
                    t.motion.jointsAt=Long.MIN_VALUE;
                    t.motion.terrain.reset();
                }
            }
            double age=com.bich.shenron.client.renderer.DomainClient.expansionAge(visual.entity,partial);
            double spread=age>=0 && age<79 ? smooth(age,9,44)*(1-smooth(age,52,79)) : 0;
            if (poses.replay(visual.entity, getAnimationProcessor().getRegisteredBones())) {
                mixer.applyMembrane(visual.track.motion, partial, spread);
                return;
            }
            mixer.apply(visual.track.motion,partial,spread,DragonPhase2.orbOut(visual.entity));
            poses.save(visual.entity);
        }
    }

    @Override public boolean shouldRender(EnderDragon entity, Frustum f, double x, double y, double z) {
        return entity.shouldRender(x, y, z) || f.isVisible(entity.getBoundingBox().inflate(20));
    }
    private static float fade(EnderDragon dragon, float partial) {
        return Mth.clamp((200 - dragon.dragonDeathTime - partial) / 20, 0, 1);
    }
    @Override public Color getRenderColor(Visual visual, float partial, int light) {
        double emerge = smooth(elapsed, 46, 96);
        return Color.ofRGBA((int)(29 + 226 * emerge), (int)(14 + 241 * emerge), (int)(52 + 203 * emerge),
                Math.round(fade(visual.entity, partial) * 255 * (float)(1 - .87 * smooth(elapsed, 0, 32) * (1 - smooth(elapsed, 42, 83)))));
    }
    @Override public RenderType getRenderType(Visual visual, ResourceLocation texture, MultiBufferSource buffers, float partial) {
        return elapsed < 83 || fade(visual.entity, partial) < 1 ? RenderType.entityTranslucent(texture)
                : super.getRenderType(visual, texture, buffers, partial);
    }
    @Override protected float getDeathMaxRotation(Visual v) { return 0; }
    @Override protected void applyRotations(Visual v, PoseStack pose, float age, float yaw, float partial, float scale) {
        rotate(v.entity, pose, partial);
    }
    private static void rotate(EnderDragon d, PoseStack pose, float partial) {
        float t = partial;
        // Pitch and roll are applied once on flight_control and bank_control.
        float y = Mth.rotLerp(t,d.yRotO,d.getYRot());
        pose.mulPose(Axis.YP.rotationDegrees(-y));
        pose.translate(0, 0, DragonSockets.MODEL_Z);
    }

    @Override public void renderCube(PoseStack stack,software.bernie.geckolib.cache.object.GeoCube cube,
                                     VertexConsumer out,int light,int overlay,int color) {
        super.renderCube(stack,Model.mixer==null?cube:Model.mixer.membrane.sample(cube),out,light,overlay,color);
    }

    @Override public void renderRecursively(PoseStack pose, Visual visual, GeoBone bone, RenderType type,
            MultiBufferSource buffers, VertexConsumer out, boolean again, float partial, int light, int overlay, int color) {
        if (!again && sockets) {
            int slot = switch (bone.getName()) {
                case "body" -> 0;
                case "neck4" -> 1;
                case "fx_wing_left" -> 2;
                case "fx_wing_right" -> 3;
                case "tail6" -> 4;
                case "fx_tail" -> 5;
                default -> -1;
            };
            if (slot >= 0) GuardianModels.socket(visual.entity, partial, slot, pose, bone,
                    0, 0, 0);
        }
        if (again && veinsPass && elapsed < 108) {
            int ignition = switch (bone.getName()) {
                case "body", "chest", "abdomen", "pelvis" -> 45;
                case "neck1", "tail1" -> 54;
                case "neck3", "tail5" -> 62;
                case "head" -> 80;
                case "tail9", "shoulder_left", "shoulder_right", "wing_left", "wing_right" -> 85;
                case "wingtip_left", "wingtip_right" -> 94;
                default -> 0;
            };
            if (ignition > 0) color = ((int)((color >>> 24) * smooth(elapsed, ignition, ignition + 11)) << 24) | 0xffffff;
        }
        if (!again && captureEffects) {
            int index = switch (bone.getName()) {
                case "fx_mouth" -> Socket.MOUTH.ordinal();
                case "jaw" -> Socket.JAW.ordinal();
                case "fx_crystal" -> Socket.CRYSTAL.ordinal();
                case "fx_chest" -> Socket.CHEST.ordinal();
                case "fx_tail" -> Socket.TAIL.ordinal();
                case "tail6" -> Socket.TAIL_MID.ordinal();
                case "fx_wing_left" -> Socket.LEFT_WING.ordinal();
                case "fx_wing_right" -> Socket.RIGHT_WING.ordinal();
                default -> -1;
            };
            if (index >= 0) {
                pose.pushPose();
                RenderUtil.translateMatrixToBone(pose,bone);
                RenderUtil.translateToPivotPoint(pose,bone);
                local.set(rootInverse).mul(pose.last().pose()).transformPosition(point.zero());
                pose.popPose();
                effectPoints[index] = new Vec3(point);
            }
        }
        super.renderRecursively(pose, visual, bone, type, buffers, out, again, partial, light, overlay, color);
    }

    @Override public void render(EnderDragon dragon, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        partial = com.bich.shenron.client.animation.FramePoseCache.partial(dragon, partial);
        animatable.entity = dragon;
        animatable.track = track(dragon);
        animatable.track.update(dragon);
        showVeins = GuardianModels.tracksMorph(dragon, partial);
        sockets = showVeins && CinematicRenderPipeline.mainView();
        elapsed = MonsterKind.ENDER_DRAGON.spawnAnimation() ? GuardianModels.age(dragon, partial) : GuardianAwakening.DURATION;
        if (sockets) GuardianAwakeningVfx.action(dragon, animatable.track.motion.action != null
                && animatable.track.motion.action != Clip.SPAWN);
        captureEffects = CinematicRenderPipeline.mainView() && !dragon.isInvisible();
        if (captureEffects) {
            java.util.Arrays.fill(effectPoints, null);
            rootInverse.set(pose.last().pose()).invert();
        }
        try {
            super.render(dragon, yaw, partial, pose, buffers, light);
            if (ShaderPackState.shadowPass() || dragon.isInvisible()) return;
            if (sockets) GuardianAwakeningVfx.aura(dragon, pose, buffers, partial);
            if (captureEffects) {
                var track = animatable.track;
                track.socketTick = dragon.level().getGameTime();
                track.origin = dragon.getPosition(partial);
                for (int i = 0; i < effectPoints.length; i++)
                    track.currentSockets[i] = effectPoints[i] == null ? null : track.origin.add(effectPoints[i]);
            }
        } finally {
            animatable.entity = null;
            animatable.track = null;
            captureEffects=false;
        }
    }

}
