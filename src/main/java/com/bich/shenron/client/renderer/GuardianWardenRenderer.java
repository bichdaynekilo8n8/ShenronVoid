package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.AbyssalTiming;
import com.bich.shenron.world.fracture.GuardianAppearance;
import com.bich.shenron.world.fracture.GuardianAttack;
import com.bich.shenron.world.fracture.GuardianAwakening;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.warden.Warden;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.Animation;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.WeakHashMap;

public final class GuardianWardenRenderer extends GeoReplacedEntityRenderer<Warden, GuardianWardenRenderer.Visual> {
    private static final ResourceLocation ASSET = GuardianModels.id("abyssal_warden");
    private static final ResourceLocation GLOW = GuardianModels.id("textures/entity/abyssal_warden_glowmask.png");
    private boolean forming, trackingMorph;


    public enum Clip {
        AWAKEN("abyssal_awakening", GuardianAwakening.DURATION), EMERGE("emerge", 80), PHASE("phase_roar", 50), ROAR("roar", 40),
        SWIPE("swipe", 40), SONIC("sonic", 45), SLAM("slam", 50), SPIKES("spikes", 45),
        LEAP("leap", 30), LAND("leap_land", 30), ECHO("echo", 50), SEIZE("seize", 60),
        BURROW("burrow", 30), ERUPT("emerge_attack", 40), GRASP("grasp", 60), HARVEST("harvest", 85),
        TOTEMS("totems", 40), BEAM("beam", 120), STAGGER("stagger", 70), DEATH("death", 100),
        IDLE("idle"), WALK("walk"), RUN("run"),
        REND("rend",48), REND_REVERSE("rend_reverse",20), FISSURE("fissure",56),
        BARRAGE("sonic_barrage",51), ENCLOSURE("grave_enclosure",118),
        CASCADE("resonance_cascade",92), HEART("heart_of_the_abyss",165);

        public final String name;
        final RawAnimation animation;
        public final int duration;

        Clip(String name) {
            this.name = name;
            animation = RawAnimation.begin().thenLoop(name);
            duration = 0;
        }

        Clip(String name, int duration) {
            this.name = name;
            animation = RawAnimation.begin().then(name, Animation.LoopType.HOLD_ON_LAST_FRAME);
            this.duration = duration;
        }
    }

    GuardianWardenRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), new Visual());
        shadowRadius = 1.1F;
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override
            public void render(PoseStack pose, Visual visual, BakedGeoModel baked, RenderType base,
                               MultiBufferSource buffers, VertexConsumer buffer, float partial, int light, int overlay) {
                if (ShaderPackState.shadowPass() || getCurrentEntity().isInvisible() || !forming && !GuardianModels.wardenGlowAvailable()) return;
                var mask = forming ? GuardianMorphMaterials.formingEdge(GuardianMorphMaterials.NEW_WARDEN,
                        GuardianAwakening.SCULK.formed(GuardianModels.age(getCurrentEntity(), partial))) : GLOW;
                if (mask == null) return;
                var type = CinematicMaterials.glow(mask);
                getRenderer().reRender(baked, pose, buffers, visual, type, buffers.getBuffer(type),
                        partial, CinematicMaterials.emissiveLight(), overlay,
                        ShenronVfxGeometry.color(forming ? .84 * GuardianAwakening.SCULK.formed(GuardianModels.age(getCurrentEntity(), partial))
                                : GuardianCombatVfx.emission(getCurrentEntity(), partial),
                                AbyssalVisuals.color(GuardianAppearance.combat(getCurrentEntity()).phase())));
            }
        });
    }

    void form(Warden boss, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        forming = true;
        try {
            render(boss, yaw, partial, pose, buffers, light);
        } finally {
            forming = false;
        }
    }

    @Override
    public RenderType getRenderType(Visual visual, ResourceLocation texture, @Nullable MultiBufferSource buffers, float partial) {
        if (!forming) return super.getRenderType(visual, texture, buffers, partial);
        var timeline = GuardianAwakening.SCULK;
        return RenderType.entityCutoutNoCull(GuardianMorphMaterials.forming(texture,
                timeline.formed(GuardianModels.age(visual.entity, partial))));
    }

    @Override public boolean shouldShowName(Warden boss) { return !forming && super.shouldShowName(boss); }

    @Override
    public void renderRecursively(PoseStack pose, Visual visual, GeoBone bone, RenderType type, MultiBufferSource buffers,
                                  VertexConsumer out, boolean reRender, float partial, int light, int overlay, int color) {
        if (!reRender && trackingMorph) {
            int slot = switch (bone.getName()) {
                case "heart" -> 0;
                case "head" -> 1;
                case "tendril_l_tip" -> 2;
                case "tendril_r_tip" -> 3;
                case "foot_l" -> 4;
                case "foot_r" -> 5;
                case "hand_l" -> 6;
                case "hand_r" -> 7;
                case "jaw" -> 8;
                case "root" -> 9;
                default -> -1;
            };
            if (slot >= 0) GuardianModels.socket(visual.entity, partial, slot, pose, bone, 0, 0, slot == 0 ? -.23F : 0);
        }
        super.renderRecursively(pose, visual, bone, type, buffers, out, reRender, partial, light, overlay, color);
    }

    private boolean warned;

    boolean available() {
        boolean valid = GuardianModels.wardenTextureAvailable() &&
                GeckoLibCache.getBakedModels().containsKey(getGeoModel().getModelResource(animatable, this)) &&
                GeckoLibCache.getBakedAnimations().containsKey(getGeoModel().getAnimationResource(animatable));
        if (!valid && !warned) com.bich.shenron.ShenronMod.LOGGER.warn("Abyssal Warden geometry, animation or texture unavailable. Using vanilla Warden until reload.");
        warned = !valid;
        return valid;
    }

    @Override
    public void render(Warden boss, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        partial = com.bich.shenron.client.animation.FramePoseCache.partial(boss, partial);
        animatable.entity = boss;
        trackingMorph = CinematicRenderPipeline.mainView() && (GuardianModels.tracksMorph(boss,partial)
                || GuardianAppearance.started(boss) >= 0 && !boss.isInvisible()
                && (boss.isDeadOrDying() || GuardianAppearance.combat(boss).attack() != GuardianAttack.IDLE));
        try {
            if (boss.isInvisible() && GuardianAppearance.combat(boss).attack() == GuardianAttack.BURROW) return;
            super.render(boss, yaw, partial, pose, buffers, light);
            if (trackingMorph) GuardianAwakeningVfx.aura(boss, pose, buffers, partial);
        } finally {
            animatable.entity = null;
            trackingMorph = false;
        }
    }

    @Override protected float getDeathMaxRotation(Visual visual) { return 0; }

    @Override
    public boolean shouldRender(Warden boss, Frustum frustum, double x, double y, double z) {
        return GuardianAppearance.combat(boss).range() > 0 || super.shouldRender(boss, frustum, x, y, z) || GuardianModels.inFrustum(boss, frustum, x, y, z, 3);
    }

    private static final class Model extends DefaultedEntityGeoModel<Visual> {
        private final com.bich.shenron.client.animation.FramePoseCache poses = new com.bich.shenron.client.animation.FramePoseCache();

        private static final class Motion {
            Clip clip, previous;
            float age, previousTime;
            double entered;
            long cast;
        }
        private final WeakHashMap<Warden,Motion> motions = new WeakHashMap<>();

        Model() { super(ASSET); }

        @Override
        public void handleAnimations(Visual visual, long id, AnimationState<Visual> state, float partial) {
            if (poses.replay(visual.entity, getAnimationProcessor().getRegisteredBones())) return;
            var tracks = com.bich.shenron.client.renderer.abyssal.AbyssalPose.current();
            if (tracks == null) {
                super.handleAnimations(visual,id,state,partial);
            } else {
                Warden boss = visual.entity;
                double now = boss.level().getGameTime()+partial;
                var combat = GuardianAppearance.combat(boss);
                double expansion = DomainClient.expansionAge(boss,partial);
                Clip next = clip(boss,combat,now,expansion,state.getLimbSwingAmount());
                float time = (float)clipAge(boss,combat,next,now,expansion,partial);
                if (time < 0) time = (float)(next == Clip.IDLE ? now%160 : Math.max(0,state.getLimbSwing()*7));
                var motion = motions.computeIfAbsent(boss,k -> new Motion());
                if (motion.clip != next || motion.cast != combat.tick()) {
                    motion.previous = motion.clip == null ? next : motion.clip;
                    motion.previousTime = motion.clip == null ? time : motion.age;
                    motion.clip = next;
                    motion.cast = combat.tick();
                    motion.entered = now;
                }
                motion.age = time;
                float blend = next == Clip.AWAKEN || combat.attack() != GuardianAttack.IDLE
                        && now-combat.tick() >= 5 && next != Clip.REND_REVERSE
                        ? 1 : (float)Math.clamp((now-motion.entered)/4,0,1);
                blend = blend*blend*(3-2*blend);
                for (var bone : getAnimationProcessor().getRegisteredBones())
                    tracks.apply(bone,next,time,motion.previous,motion.previousTime,blend);
                visual.locomotion = next.duration == 0;
                setCustomAnimations(visual,id,state);
            }
            poses.save(visual.entity);
        }

        @Override
        public void setCustomAnimations(Visual visual, long id, AnimationState<Visual> state) {
            if (visual.entity == null) return;
            Warden warden = visual.entity;
            double now = warden.level().getGameTime()+state.getPartialTick();
            var cast = GuardianAppearance.combat(warden);
            var hud = GuardianAppearance.abyssalHud(warden);
            int cue = hud != null && hud.actionStart() == cast.tick() ? hud.cue() : 0;
            int attack = cast.abyssalState(), phase = Math.max(1, cast.phase());
            double age = now - cast.tick();
            double inhalation = com.bich.shenron.world.fracture.AbyssalCues.charge(attack, phase, age, cue);
            double recoil = com.bich.shenron.world.fracture.AbyssalCues.recoil(attack, phase, age, cue);
            long heartTick = GuardianAppearance.beat(warden);
            double beat = heartTick >= 0 ? 1 - com.bich.shenron.world.fracture.FractureTimeline.smooth(now - heartTick, 0, 9) : 0;
            float spread = (float)(.12 * inhalation - .087 * recoil + .044 * beat);
            getBone("ribs_l").ifPresent(bone -> bone.setRotY(bone.getRotY() + spread));
            getBone("ribs_r").ifPresent(bone -> bone.setRotY(bone.getRotY() - spread));
            if (!visual.locomotion) {
                float echo = (float)(.145 * inhalation + .10 * recoil);
                getBone("tendril2_l_tip").ifPresent(bone -> bone.setRotZ(bone.getRotZ() + echo));
                getBone("tendril2_r_tip").ifPresent(bone -> bone.setRotZ(bone.getRotZ() - echo));
                return;
            }
            float listen = (float)(1-Mth.clamp((now-GuardianAppearance.sense(warden))/15,0,1));
            float lean = Mth.clamp(Mth.wrapDegrees(warden.yBodyRot-warden.yBodyRotO),-12,12)*Mth.DEG_TO_RAD*.78F;
            getBone("hips").ifPresent(hips -> hips.setRotZ(hips.getRotZ()-lean*.6F));
            getBone("torso").ifPresent(torso -> torso.setRotZ(torso.getRotZ()+lean));
            getBone("tendril_l_tip").ifPresent(horn -> horn.setRotY(horn.getRotY()+.16F*listen));
            getBone("tendril_r_tip").ifPresent(horn -> horn.setRotY(horn.getRotY()-.16F*listen));
            var data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            getBone("head").ifPresent(head -> {
                head.setRotX(head.getRotX() + Mth.clamp(data.headPitch(), -35, 35) * Mth.DEG_TO_RAD);
                head.setRotY(head.getRotY() + Mth.clamp(data.netHeadYaw(), -55, 55) * Mth.DEG_TO_RAD);
            });
        }
    }

    static final class Visual implements GeoReplacedEntity {
        private Warden entity;
        private boolean locomotion;
        private final WeakHashMap<Warden, AnimatableManager<Visual>> managers = new WeakHashMap<>();
        private final AnimatableInstanceCache cache = new AnimatableInstanceCache(this) {
            @Override @SuppressWarnings("unchecked")
            public <T extends GeoAnimatable> AnimatableManager<T> getManagerForId(long id) {
                return (AnimatableManager<T>) managers.computeIfAbsent(entity, ignored -> new AnimatableManager<>(Visual.this));
            }
        };

        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
        @Override public EntityType<?> getReplacingEntityType() { return EntityType.WARDEN; }
        @Override public double getTick(Object entity) { return ((Entity)entity).level().getGameTime(); }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new Controller(this));
        }
    }

    public static Clip clip(Warden boss, GuardianAppearance.Combat combat, double now, double expansion, float limbSpeed) {
        if (boss.isDeadOrDying()) return Clip.DEATH;
        if (now < GuardianAppearance.awakeningEnd(boss)) return Clip.AWAKEN;
        if (combat.attack() == GuardianAttack.IDLE && expansion >= 0 && expansion < Clip.SLAM.duration) return Clip.SLAM;
        return switch (combat.attack()) {
            case PHASE, SPAWN -> Clip.PHASE;
            case STAGGER -> Clip.STAGGER;
            case SWIPE -> Clip.SWIPE;
            case ABYSSAL_REND -> {
                var hud = GuardianAppearance.abyssalHud(boss);
                yield now-combat.tick() >= 28 && hud != null && hud.actionStart() == combat.tick()
                        && hud.cue() >= 2 ? Clip.REND_REVERSE : Clip.REND;
            }
            case ROAR -> Clip.ROAR;
            case SLAM -> Clip.SLAM;
            case SCULK_FISSURE -> Clip.FISSURE;
            case SONIC -> Clip.SONIC;
            case SONIC_BARRAGE -> Clip.BARRAGE;
            case SPIKES -> Clip.SPIKES;
            case LEAP -> combat.impact() < 0 ? Clip.LEAP : Clip.LAND;
            case ECHO -> Clip.ECHO;
            case SEIZE -> Clip.SEIZE;
            case BURROW -> combat.impact() < 0 ? Clip.BURROW : Clip.ERUPT;
            case GRASP -> Clip.GRASP;
            case GRAVE_ENCLOSURE -> Clip.ENCLOSURE;
            case HARVEST -> Clip.HARVEST;
            case SHRIEKER -> Clip.TOTEMS;
            case RESONANCE_CASCADE -> Clip.CASCADE;
            case HEART_OF_THE_ABYSS -> Clip.HEART;
            case SOUL_BEAM -> Clip.BEAM;
            case IDLE -> {
                double speed = Math.hypot(boss.getX() - boss.xo, boss.getZ() - boss.zo);
                yield speed > .24 || limbSpeed > .68F ? Clip.RUN : speed > .012 || limbSpeed > .06F ? Clip.WALK : Clip.IDLE;
            }
            default -> Clip.IDLE;
        };
    }

    public static double clipAge(Warden boss, GuardianAppearance.Combat combat, Clip clip, double now, double expansion, float partial) {
        if (clip == Clip.DEATH) return boss.deathTime + partial;
        if (clip == Clip.AWAKEN) return Math.max(0, now - GuardianAppearance.started(boss));
        if (clip == Clip.SLAM && combat.attack() == GuardianAttack.IDLE) return expansion;
        double age = Math.max(0,now-combat.tick());
        return switch (combat.attack()) {
            case IDLE -> -1;
            case ABYSSAL_REND -> clip == Clip.REND_REVERSE ? Math.max(0,age-28) : age;
            case SONIC_BARRAGE -> {
                int fire = AbyssalTiming.pulse(combat.abyssalState(),combat.phase(),0);
                if (age <= fire) yield age*26/fire;
                int gap = AbyssalTiming.barrageInterval(combat.phase());
                int last = fire + gap*(AbyssalTiming.barrageShots(combat.phase())-1);
                if (age >= last) yield Math.min(51,38 + age-last);
                yield 26+(age-fire)%gap*12/gap;
            }
            default -> combat.abyssalAge(now);
        };
    }

    private static final class Controller extends AnimationController<Visual> {
        private double seek = -1;

        Controller(Visual visual) {
            super(visual, "guardian", 5, Controller::select);
        }

        private static PlayState select(AnimationState<Visual> state) {
            var controller = (Controller)state.getController();
            var visual = state.getAnimatable();
            Warden boss = visual.entity;
            double now = boss.level().getGameTime() + (double)state.getPartialTick();
            var combat = GuardianAppearance.combat(boss);
            double expansion = DomainClient.expansionAge(boss, state.getPartialTick());
            Clip clip = clip(boss, combat, now, expansion, state.getLimbSwingAmount());
            double age = clipAge(boss, combat, clip, now, expansion, state.getPartialTick());
            visual.locomotion = clip.duration == 0;
            controller.seek = age < 0 ? -1 : Math.min(age, clip.duration - 0.01);
            int blend = clip == Clip.AWAKEN ? 0 : 5;
            if (combat.attack() != GuardianAttack.IDLE && clip != Clip.AWAKEN && clip != Clip.DEATH) {
                // Seeking an already active cast must not hide its hit under a fresh transition.
                blend = age >= 5 ? 0 : AbyssalTiming.timeline(combat.abyssalState(), combat.phase()).at(5);
            }
            controller.transitionLength(blend);
            state.setAnimation(clip.animation);
            return PlayState.CONTINUE;
        }

        @Override
        protected double adjustTick(double tick) {
            double relative = super.adjustTick(tick);
            return getAnimationState() == State.RUNNING && seek >= 0 ? seek : relative;
        }
    }
}
