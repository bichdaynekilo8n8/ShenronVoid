package com.bich.shenron.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;

/** Small local soul shards; the three spawn parameters encode displacement toward the core. */
public final class SovereignSoulParticle extends TextureSheetParticle {
    private final double startX,startY,startZ,deltaX,deltaY,deltaZ;
    private final double bend;
    private final java.lang.ref.WeakReference<com.bich.shenron.entity.ShenronBossEntity> ritualOwner;
    private SovereignSoulParticle(ClientLevel level,double x,double y,double z,
                                  double dx,double dy,double dz,SpriteSet sprites) {
        super(level,x,y,z);
        var owner=com.bich.shenron.client.event.ShenronAwakeningClientEvents.getRitualBoss();
        ritualOwner=owner==null?null:new java.lang.ref.WeakReference<>(owner);
        startX=x;startY=y;startZ=z;deltaX=dx;deltaY=dy;deltaZ=dz;
        bend=(random.nextDouble()-.5)*.5;
        lifetime=24;hasPhysics=false;gravity=0;quadSize=.06F;
        rCol=.78F;gCol=.65F;bCol=1;alpha=.0F;
        pickSprite(sprites);
    }
    @Override
    public void tick() {
        if(ritualOwner!=null){var owner=ritualOwner.get();if(owner==null||owner.level()!=level||!owner.canRenderRebirth()){remove();return;}}
        xo=x;yo=y;zo=z;
        if(age++>=lifetime) { remove();return; }
        float f=age/(float)lifetime;
        double p=com.bich.shenron.combat.ShenronPhase5Rules.smooth(f);
        double arc=Math.sin(f*Math.PI);
        setPos(startX+deltaX*p+bend*arc,startY+deltaY*p+.25*arc,
                startZ+deltaZ*p-bend*arc);
        alpha=(float)Math.sin(Math.PI*f)*.85F;
        quadSize=.035F+.035F*(1-f);
        oRoll=roll;roll+=.06F;
    }
    @Override
    protected int getLightColor(float partial) { return 0xF000F0; }
    @Override
    public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
    public static final class Factory implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        public Factory(SpriteSet sprites) { this.sprites=sprites; }
        @Override
        public Particle createParticle(SimpleParticleType type,ClientLevel level,
                                       double x,double y,double z,double dx,double dy,double dz) {
            return new SovereignSoulParticle(level,x,y,z,dx,dy,dz,sprites);
        }
    }
}
