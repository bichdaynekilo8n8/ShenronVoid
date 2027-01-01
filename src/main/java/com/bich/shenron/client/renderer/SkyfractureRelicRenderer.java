package com.bich.shenron.client.renderer;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.item.SkyfractureRelicItem;
import com.bich.shenron.world.altar.CovenantClientConfig;
import com.bich.shenron.world.fracture.FracturePacket;
import com.bich.shenron.world.fracture.RelicComponents;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.UnknownGateway;
import com.bich.shenron.world.fracture.UnknownGatewayPacket;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedItemGeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

public final class SkyfractureRelicRenderer extends GeoItemRenderer<SkyfractureRelicItem> {
    static double gatewayShell;
    private static double resonanceEnvelope(double age, double duration) {
        return smooth(age, 0, duration * .18) * (1 - smooth(age, duration * .64, duration));
    }

    private static final ResourceLocation RELIC =
            ResourceLocation.fromNamespaceAndPath(ShenronMod.MODID, "skyfracture_relic");
    private static final ResourceLocation GLOW = RELIC.withPath("textures/item/skyfracture_relic_glowing.png");
    private static final ResourceLocation SEAL = RELIC.withPath("textures/item/skyfracture_relic_seal.png");
    private static final ResourceLocation ANIMATIONS = RELIC.withPath("animations/item/skyfracture_relic.animation.json");
    private static final ResourceLocation AURA = RELIC.withPath("textures/item/relic_orbit.png");
    private boolean auraPass;
    private double handTime;
    private int renderedMask;
    private int resonance;
    private double phenomenonGlow;
    private double guardianGlow;
    private boolean emissionPass, sealPass;
    private int domainTint;
    private RelicEnergy focus, incoming;
    private double focusPower, arrival, convergence, tremor;
    private double pickup, mergeReveal=1;
    private double resonancePower, resonanceAge;
    private int resonanceMask;

    public SkyfractureRelicRenderer() {
        super(new DefaultedItemGeoModel<>(RELIC));
        addRenderLayer(new GeoRenderLayer<>(this) {
            @Override
            public void render(PoseStack pose, SkyfractureRelicItem item, BakedGeoModel model, RenderType type,
                               MultiBufferSource buffers, VertexConsumer vertices, float partial, int light, int overlay) {
                if (ShaderPackState.shadowPass()) return;
                double tick = item.getAnimatableInstanceCache().getManagerForId(getInstanceId(item)).getLastUpdateTime();
                double phase = tick * Math.TAU / (60 - 5 * resonance) + .35 * phenomenonGlow;
                int charges = Integer.bitCount(renderedMask);
                double pulse = CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? 0 : .048 * Math.cos(phase);
                double assemblyGlow = smooth(assembly,242,350) * (.14 + .24 *
                        smooth(assembly,378,416) * (1-smooth(assembly,418,437)));
                double alpha = (.15 + .077 * charges + .02 * resonance + pulse
                        + .18 * phenomenonGlow + .19 * guardianGlow + assemblyGlow + .23 * pickup)
                        * CinematicMaterials.emission();
                alpha = boundedGlow(alpha);
                emissionPass = true;
                try {
                    var glow = CinematicMaterials.glow(GLOW);
                    getRenderer().reRender(model, pose, buffers, item, glow, buffers.getBuffer(glow),
                            partial, CinematicMaterials.emissiveLight(), overlay, domainTint == 0
                                    ? ShenronVfxGeometry.color(alpha, 0xb7a9ca)
                                    : ShenronVfxGeometry.color(boundedGlow(alpha + (domainTint >>> 24) / 380.0),
                                            domainTint & 0xffffff));
                    if (renderedMask != 0) {
                        var aura = CinematicMaterials.glow(AURA);
                        auraPass = true;
                        try {
                            getRenderer().reRender(model, pose, buffers, item, aura, buffers.getBuffer(aura),
                                    partial, CinematicMaterials.emissiveLight(), overlay, 0xffffff);
                        } finally {
                            auraPass = false;
                        }
                    }
                    if (renderedMask != 0 || focusPower > .015 || arrival > .015) {
                        sealPass = true;
                        var seal = CinematicMaterials.glow(SEAL);
                        getRenderer().reRender(model,pose,buffers,item,seal,buffers.getBuffer(seal),partial,CinematicMaterials.emissiveLight(),
                                overlay,ShenronVfxGeometry.color(.83,0xffffff));
                    }
                } finally {
                    emissionPass = sealPass = false;
                }
            }
        });
    }

    private static double assembly = -1;
    private static java.util.Map<String, software.bernie.geckolib.animation.keyframe.BoneAnimation> assemblyTracks;

    static void assembly(double age,Runnable draw) {
        double previous=assembly;
        var previousTracks=assemblyTracks;
        var clips=software.bernie.geckolib.cache.GeckoLibCache.getBakedAnimations().get(ANIMATIONS);
        var animation=clips==null ? null : clips.getAnimation("animation.skyfracture_relic.assembly");
        assemblyTracks=animation==null ? java.util.Map.of() : AltarSigilRenderer.tracks(animation);
        assembly=age;
        try { draw.run(); }
        finally { assembly=previous; assemblyTracks=previousTracks; }
    }

    private static double boundedGlow(double alpha) {
        return ShaderPackState.active() ? Math.min(.64,alpha*.81) : Math.min(.88,alpha);
    }

    private static boolean inHand(ItemDisplayContext context) {
        return context != null && (context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }

    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                       MultiBufferSource buffers, int light, int overlay) {
        var minecraft = Minecraft.getInstance();
        var gateway = UnknownGatewayPacket.client(minecraft.level);
        boolean localHand=minecraft.player!=null && context!=null && context.firstPerson();
        float partial = CinematicRenderPipeline.partialTick(minecraft.getTimer().getGameTimeDeltaPartialTick(false));
        if (gateway != null && inHand(context) && gateway.packet().scene() != null
                && minecraft.level.getEntity(gateway.packet().scene().carrierId()) instanceof net.minecraft.world.entity.player.Player holder) {
            var scene = gateway.packet().scene();
            var held = scene.offHand() ? holder.getOffhandItem() : holder.getMainHandItem();
            var seal = stack.get(RelicComponents.SEAL.get());
            double age = gateway.age(minecraft.level.getGameTime(), partial);
            boolean projected = switch (scene.stage()) {
                case OPENING -> com.bich.shenron.world.fracture.GatewayRitualTimeline.ease(
                        com.bich.shenron.world.fracture.GatewayRitualTimeline.canonicalAge(scene.duration(),age),800,896) <= .995;
                case FAILED, CANCELLED -> age < scene.duration()-1;
                default -> false;
            };
            if (projected && holder.position().distanceToSqr(scene.center()) < 32*32
                    && seal != null && seal.equals(held.get(RelicComponents.SEAL.get())))
                return;
        }
        int previousTint = domainTint;
        domainTint = !inHand(context) ? 0
                : SkyfractureRelicItem.veiled(stack) && VictoryClient.crossing() && CovenantClientConfig.REALITY_EFFECTS.get()
                ? (CovenantClientConfig.REALITY_REDUCED_FLASH.get() ? 0x42b74f84 : 0xbbef406e)
                : DomainClient.resonance(stack, partial);
        if (gateway!=null && inHand(context) && gateway.packet().recallAt()>=0
                && minecraft.level!=null && RelicEnergy.awakened(stack.getOrDefault(RelicComponents.ENERGY.get(),0))) {
            double age=minecraft.level.getGameTime()-gateway.packet().recallAt()+partial;
            double recall=smooth(age,0,5)*(1-smooth(age,20,60));
            if (recall>.01) domainTint=((int)(136*recall)<<24)|0xbc66ff;
        }
        int previous = renderedMask;
        int previousResonance = resonance, previousMask = resonanceMask;
        double previousResonancePower = resonancePower, previousResonanceAge = resonanceAge;
        double previousGlow = phenomenonGlow, previousTime = handTime;
        handTime = minecraft.level == null ? 0 : minecraft.level.getGameTime()+partial;
        double previousGuardianGlow = guardianGlow;
        var previousFocus = focus;
        var previousIncoming = incoming;
        double previousPower = focusPower, previousArrival = arrival, previousConvergence = convergence, previousTremor = tremor;
        double previousPickup = pickup;
        double previousReveal = mergeReveal;
        focus = incoming = null;
        focusPower = arrival = convergence = tremor = pickup = 0;
        mergeReveal = 1;
        renderedMask = stack.getOrDefault(RelicComponents.ENERGY.get(), 0) & RelicEnergy.ALL;
        resonance = gateway != null && localHand && RelicEnergy.awakened(renderedMask)
                ? gateway.packet().resonance() : 0;
        phenomenonGlow = inHand(context) ? VictoryClient.glow(partial) : 0;
        guardianGlow = 0;
        resonanceMask = 0;
        resonancePower = resonanceAge = 0;
        if (inHand(context) && minecraft.level != null && CovenantClientConfig.REALITY_EFFECTS.get()) {
            var level = minecraft.level;
            var seal = stack.get(RelicComponents.SEAL.get());
            for (var active : RelicPreview.effects(level)) {
                var effect = active.effect();
                double age = active.age(level.getGameTime(), partial);
                if (effect.kind() == FracturePacket.Kind.CLAIM && seal!=null
                        && level.getEntity(effect.actorId()) instanceof Player claimant
                        && (seal.equals(claimant.getMainHandItem().get(RelicComponents.SEAL.get()))
                        || seal.equals(claimant.getOffhandItem().get(RelicComponents.SEAL.get())))) {
                    pickup=smooth(age,26,34)*(1-smooth(age,35,44));
                }
                if (effect.kind() == FracturePacket.Kind.RELIC_TARGET || effect.kind() == FracturePacket.Kind.RELIC_CHANNEL) {
                    if (seal == null || !(level.getEntity(effect.holderId()) instanceof Player owner)) continue;
                    var hand = effect.offHand() ? owner.getOffhandItem() : owner.getMainHandItem();
                    if (!seal.equals(hand.get(RelicComponents.SEAL.get()))) continue;
                    focus = effect.energy();
                    int launch=com.bich.shenron.world.fracture.RelicFlight.CHARGE;
                    if (effect.kind()==FracturePacket.Kind.RELIC_TARGET) {
                        double resonance=RelicCinematics.targetGlowAge(active,age);
                        focusPower=effect.strength()*smooth(resonance,0,8)*(.68+.22*Math.sin(resonance*.28));
                    } else focusPower=(.28+.68*smooth(age,0,launch))*(1-smooth(age,launch,launch+6));
                    guardianGlow = Math.max(guardianGlow, focusPower);
                    continue;
                }
                if (effect.kind() == FracturePacket.Kind.ABSORPTION || effect.kind() == FracturePacket.Kind.FINAL_CONVERGENCE) {
                    if (seal == null || !(level.getEntity(effect.actorId()) instanceof Player owner)
                            || !(seal.equals(owner.getMainHandItem().get(RelicComponents.SEAL.get()))
                            || seal.equals(owner.getOffhandItem().get(RelicComponents.SEAL.get())))) continue;
                    double t = age / effect.duration();
                    if (effect.kind() == FracturePacket.Kind.ABSORPTION && t >= .83) {
                        incoming = effect.energy();
                        arrival = smooth(t, .83, .91) * (1-smooth(t,.96,1));
                    } else if (effect.kind() == FracturePacket.Kind.FINAL_CONVERGENCE) {
                        convergence = smooth(age,20,38) * (1 - .73*smooth(age,97,137));
                        tremor = smooth(age,0,12) * (1-smooth(age,16,29));
                        mergeReveal = .14 + .86*smooth(age,101,120);
                    }
                    guardianGlow = Math.max(guardianGlow, resonanceEnvelope(age, effect.duration()));
                    continue;
                }
                if (effect.kind() == FracturePacket.Kind.RESONANCE && effect.phenomenon() != null && seal != null
                        && CovenantClientConfig.REALITY_EFFECTS.get() && level.getEntity(effect.actorId()) instanceof Player actor
                        && (seal.equals(actor.getOffhandItem().get(RelicComponents.SEAL.get()))
                        || seal.equals(actor.getMainHandItem().get(RelicComponents.SEAL.get())))
                        && !UnknownGatewayPacket.suppresses(level,actor.position())) {
                    resonanceAge = age;
                    resonanceMask = effect.energyMask() & RelicEnergy.ALL;
                    double factor = effect.phenomenon().preview() ? 1 : PhenomenonPresentation.fade(level,partial);
                    resonancePower = factor * (.39+.61*effect.strength()) * resonanceEnvelope(age,effect.duration());
                    phenomenonGlow = Math.max(phenomenonGlow, resonancePower * (.78 + .22 * Math.cos(age*.27)));
                }
                if (!localHand) continue;
                if (effect.kind() == FracturePacket.Kind.GUARDIAN_READY || effect.kind() == FracturePacket.Kind.GUARDIAN_DENIED)
                    guardianGlow = Math.max(guardianGlow, resonanceEnvelope(age, effect.duration())
                            * (.47 + .41 * Math.sin((level.getGameTime() + partial) * .16)));
                if (!CovenantClientConfig.REALITY_EFFECTS.get()) continue;
                if (effect.kind() == FracturePacket.Kind.VOID_HEARTBEAT || effect.kind() == FracturePacket.Kind.INFERNAL_ERUPTION
                        || effect.kind() == FracturePacket.Kind.VOID_THUNDERSTORM || effect.kind() == FracturePacket.Kind.ABYSS_LIGHTNING)
                    phenomenonGlow = Math.max(phenomenonGlow, .55 * effect.strength()
                            * PhenomenonPresentation.shake(effect, minecraft.player.position(), age));
            }
            phenomenonGlow *= PhenomenonPresentation.fade(level, partial);
        }
        try {
            super.renderByItem(stack, context, pose, buffers, light, overlay);
        } finally {
            domainTint = previousTint;
            renderedMask = previous;
            resonance = previousResonance;
            resonanceMask = previousMask;
            resonancePower = previousResonancePower;
            resonanceAge = previousResonanceAge;
            phenomenonGlow = previousGlow;
            handTime = previousTime;
            guardianGlow = previousGuardianGlow;
            focus = previousFocus;
            incoming = previousIncoming;
            focusPower = previousPower;
            arrival = previousArrival;
            convergence = previousConvergence;
            tremor = previousTremor;
            pickup = previousPickup;
            mergeReveal = previousReveal;
        }
    }

    @Override
    public void renderRecursively(PoseStack pose, SkyfractureRelicItem item, GeoBone bone, RenderType type,
                                  MultiBufferSource buffers, VertexConsumer out, boolean reRender, float partial,
                                  int light, int overlay, int color) {
        RelicEnergy aura = switch (bone.getName()) {
            case "aura_abyssal" -> RelicEnergy.ABYSSAL;
            case "aura_destruction" -> RelicEnergy.DESTRUCTION;
            case "aura_eternity" -> RelicEnergy.ETERNITY;
            default -> null;
        };
        if (auraPass) {
            if (aura == null) {
                super.renderRecursively(pose, item, bone, type, buffers, out, reRender, partial, light, overlay, 0);
                return;
            }
            if (!aura.present(renderedMask)) return;
            double pulse = CinematicMaterials.reduced() ? .81
                    : RelicEnergyRender.Profile.of(aura).pulse(handTime, aura.ordinal() * .21);
            double opacity = boundedGlow(pulse * (.57 - .075 * (Integer.bitCount(renderedMask) - 1))
                    * CinematicMaterials.emission());
            int tint = switch (aura) {
                case ABYSSAL -> 0x76eac1;
                case DESTRUCTION -> 0xe53938;
                case ETERNITY -> 0xc9b7ef;
            };
            pose.pushPose();
            try {
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float) ((aura.ordinal() * 119
                        + (CinematicMaterials.reduced() ? 0 : handTime * (1.43 + aura.ordinal() * .35))) % 360)));
                super.renderRecursively(pose, item, bone, type, buffers, out, reRender, partial, light, overlay,
                        ShenronVfxGeometry.color(opacity, tint));
            } finally {
                pose.popPose();
            }
            return;
        }
        if (aura != null) return;
        RelicEnergy emblem = switch (bone.getName()) {
            case "abyssal_emblem" -> RelicEnergy.ABYSSAL;
            case "destruction_emblem" -> RelicEnergy.DESTRUCTION;
            case "eternity_emblem" -> RelicEnergy.ETERNITY;
            default -> null;
        };
        boolean detailBone=emblem!=null || "inner_core".equals(bone.getName()) || "seal_fragments".equals(bone.getName());
        if (detailBone && !sealPass) return;
        if (emblem!=null && !emblem.present(renderedMask)
                && (incoming!=emblem || arrival<=.015) && (focus!=emblem || focusPower<=.015)) return;
        RelicEnergy energy = switch (bone.getName()) {
            case "shard_1" -> RelicEnergy.ABYSSAL;
            case "shard_2" -> RelicEnergy.DESTRUCTION;
            case "shard_3" -> RelicEnergy.ETERNITY;
            default -> null;
        };
        double response = energy == null ? 0 : energy == incoming ? arrival : energy == focus ? focusPower
                : energy.present(renderedMask) ? convergence : 0;
        if (emissionPass && bone.getName().equals("core") && resonancePower > .005 && resonanceMask == RelicEnergy.ALL) {
            color = ShenronVfxGeometry.color((color >>> 24)/255.0 + .37*resonancePower,0xffeac2);
        }
        if (emissionPass && energy != null) {
            int gain = color >>> 24;
            if (energy.present(resonanceMask))
                gain = Math.min(255,gain + (int)(resonancePower*59*(.71+.29*Math.cos(resonanceAge*.24+energy.ordinal()*2))));
            color = domainTint != 0 && (domainTint & 0xffffff) == energy.color()
                    ? domainTint : energy.present(renderedMask) || response > 0
                    ? ShenronVfxGeometry.color(boundedGlow((energy.present(renderedMask) ? gain / 255.0 : .055) + .55 * response),
                            energy.relicLight())
                    : (gain / 4) << 24 | 0xa89bb9;
        }
        boolean moving = inHand(renderPerspective) && energy != null && (response > .005 || energy.present(renderedMask))
                && !CinematicMaterials.reduced();
        pose.pushPose();
        try {
            if (tremor > 0 && bone.getParent() == null && !CinematicMaterials.reduced()) {
                pose.translate(.007*tremor*Math.sin(handTime*2.05),.009*tremor*Math.sin(handTime*1.24),0);
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float)(1.9*tremor*Math.sin(handTime*1.48))));
            }
            if (assembly >= 0) {
                var track=assemblyTracks.get(bone.getName());
                if(track!=null) {
                    var at=AltarSigilRenderer.sample(track.positionKeyFrames(),Math.clamp(assembly-com.bich.shenron.world.fracture.FractureTimeline.ASSEMBLY,0,192),0);
                    pose.translate(-at.x/16,at.y/16,at.z/16);
                }
            }
            if(moving) {
                double breathe=.014*(RelicEnergyRender.Profile.of(energy).pulse(handTime,energy.ordinal()*.13)-.8)
                        + .061*response;
                double angle=energy.ordinal()*2.094;
                pose.translate(Math.cos(angle)*breathe,.014*Math.sin(handTime*.19)*response,Math.sin(angle)*breathe);
            }
            if (energy != null && gatewayShell > 0 && renderPerspective == ItemDisplayContext.GROUND) {
                double angle = energy.ordinal() * Math.TAU/3;
                pose.translate(Math.cos(angle)*.16*gatewayShell,.055*gatewayShell,Math.sin(angle)*.16*gatewayShell);
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float)(8*gatewayShell)));
            }
            if (!reRender) RelicHand.capture(currentItemStack, renderPerspective, pose, bone);
            if(emissionPass && "inner_core".equals(bone.getName()))
                color=ShenronVfxGeometry.color(boundedGlow(RelicEnergy.awakened(renderedMask) ? .79*mergeReveal+.09*gatewayShell : .075),0xead6ff);
            if(emissionPass && "seal_fragments".equals(bone.getName()))
                color=ShenronVfxGeometry.color(boundedGlow(RelicEnergy.awakened(renderedMask) ? .64*mergeReveal : .026),0xe4a8ff);
            if(emblem!=null) {
                double accent = emblem==incoming ? arrival : emblem==focus ? focusPower : convergence;
                double lightStrength = emblem.present(renderedMask) ? .57+.21*accent : accent*.66;
                color=ShenronVfxGeometry.color(boundedGlow(lightStrength),emblem.relicLight());
            }
            // Transparent atlas texels suppress ordinary cubes in the seal pass. The two interior bones own the atlas islands.
            super.renderRecursively(pose,item,bone,type,buffers,out,reRender,partial,light,overlay,
                    sealPass && !detailBone ? 0 : color);
        } finally {
            pose.popPose();
        }
    }

    @Override
    public RenderType getRenderType(SkyfractureRelicItem item, ResourceLocation texture,
                                    MultiBufferSource buffers, float partial) {
        return RenderType.entityCutoutNoCull(texture);
    }
}
