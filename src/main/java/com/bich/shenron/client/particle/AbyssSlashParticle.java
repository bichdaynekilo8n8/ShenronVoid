package com.bich.shenron.client.particle;

import com.bich.shenron.particle.AbyssSlashOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Crescent mesh render for server-side virtual Abyss Strike projectiles.
 * Uses particle-atlas textures and never spawns a second damage-bearing entity.
 * Each payload is a 2-tick visual snapshot; gameplay remains server-authoritative.
 */
public final class AbyssSlashParticle extends TextureSheetParticle {
    private static final int SEGMENTS = 14;
    private final float yaw;
    private final float pitch;
    private final float visualScale;
    private final int layer;

    private AbyssSlashParticle(ClientLevel level, double x, double y, double z,
                               SpriteSet sprites, AbyssSlashOptions options) {
        super(level, x, y, z);
        this.yaw = options.yaw();
        this.pitch = options.pitch();
        this.visualScale = Mth.clamp(options.scale(), .45F, 1.10F);
        this.layer = Mth.clamp(options.layer(), 0, 2);
        this.lifetime = 2;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 1.0F;
        this.rCol = this.gCol = this.bCol = 1.0F;
        this.alpha = baseAlpha();
        // One particle definition with three textures, fixed per visual layer.
        this.setSprite(sprites.get(this.layer, 2));
        // Advance gently between server updates; a new snapshot replaces this next tick.
        float yRad = (float) Math.toRadians(this.yaw);
        float pRad = (float) Math.toRadians(this.pitch);
        float lateral = Mth.cos(pRad) * 1.15F;
        this.xd = Mth.sin(yRad) * lateral;
        this.yd = -Mth.sin(pRad) * 1.15F;
        this.zd = Mth.cos(yRad) * lateral;
    }

    private float baseAlpha() {
        return this.layer == 0 ? 1.0F : this.layer == 1 ? .58F : .52F;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) {
            this.remove();
            return;
        }
        this.x += this.xd;
        this.y += this.yd;
        this.z += this.zd;
        this.alpha = baseAlpha() * (1.0F - .45F * this.age / this.lifetime);
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 c = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - c.x());
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - c.y());
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - c.z());
        Quaternionf rotation = new Quaternionf()
                .rotationY((float) Math.toRadians(this.yaw))
                .rotateX((float) Math.toRadians(this.pitch));
        float size = this.visualScale * (this.layer == 1 ? 1.10F : 1.0F);
        if (this.layer == 2) {
            renderTrail(buffer, rotation, px, py, pz, size);
            return;
        }

        for (int i = 0; i < SEGMENTS; i++) {
            float t0 = -1.0F + i * 2.0F / SEGMENTS;
            float t1 = -1.0F + (i + 1) * 2.0F / SEGMENTS;
            float x0 = 1.35F * t0;
            float x1 = 1.35F * t1;
            float y0 = -.22F + .55F * t0*t0;
            float y1 = -.22F + .55F * t1*t1;
            float w0 = .22F * (float) Math.pow(Math.max(0.0F, 1.0F-t0*t0), .67D);
            float w1 = .22F * (float) Math.pow(Math.max(0.0F, 1.0F-t1*t1), .67D);
            float z0 = -.07F * (1.0F-t0*t0);
            float z1 = -.07F * (1.0F-t1*t1);
            float u0 = (float) i / SEGMENTS;
            float u1 = (float) (i+1) / SEGMENTS;
            Vector3f a = point(rotation,px,py,pz,x0,y0+w0,z0,size);
            Vector3f b = point(rotation,px,py,pz,x0,y0-w0,z0,size);
            Vector3f d = point(rotation,px,py,pz,x1,y1-w1,z1,size);
            Vector3f e = point(rotation,px,py,pz,x1,y1+w1,z1,size);
            quad(buffer,a,b,d,e,u0,0,u1,1);
        }
    }

    private void renderTrail(VertexConsumer buffer, Quaternionf rotation,
                             float px,float py,float pz,float size) {
        // ~2.9 blocks after scaling: nearly one full 3-block flight step.
        float start = -3.55F;
        float end = -.12F;
        Vector3f a = point(rotation,px,py,pz,-.025F,0,start,size);
        Vector3f b = point(rotation,px,py,pz,.025F,0,start,size);
        Vector3f c = point(rotation,px,py,pz,.16F,0,end,size);
        Vector3f d = point(rotation,px,py,pz,-.16F,0,end,size);
        quad(buffer,a,b,c,d,0,0,1,1);
        Vector3f e = point(rotation,px,py,pz,0,-.025F,start,size);
        Vector3f f = point(rotation,px,py,pz,0,.025F,start,size);
        Vector3f g = point(rotation,px,py,pz,0,.16F,end,size);
        Vector3f h = point(rotation,px,py,pz,0,-.16F,end,size);
        quad(buffer,e,f,g,h,0,0,1,1);
    }

    private static Vector3f point(Quaternionf r,float px,float py,float pz,
                                   float x,float y,float z,float size) {
        Vector3f p = new Vector3f(x*size,y*size,z*size);
        r.transform(p);
        return p.add(px,py,pz);
    }

    private void quad(VertexConsumer buffer,Vector3f a,Vector3f b,
                      Vector3f c,Vector3f d,float u0,float v0,float u1,float v1) {
        // ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT consumes QUADS, not triangles.
        add(buffer,a,u0,v0);
        add(buffer,b,u0,v1);
        add(buffer,c,u1,v1);
        add(buffer,d,u1,v0);
        // Double-sided: readable from behind and beside the projectile.
        add(buffer,d,u1,v0);
        add(buffer,c,u1,v1);
        add(buffer,b,u0,v1);
        add(buffer,a,u0,v0);
    }

    private void add(VertexConsumer buffer,Vector3f p,float u,float v) {
        float atlasU = Mth.lerp(u,this.getU0(),this.getU1());
        float atlasV = Mth.lerp(v,this.getV0(),this.getV1());
        buffer.addVertex(p.x(),p.y(),p.z())
                .setUv(atlasU,atlasV)
                .setColor(this.rCol,this.gCol,this.bCol,this.alpha)
                .setLight(0xF000F0);
    }

    @Override
    protected int getLightColor(float partialTick) { return 0xF000F0; }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Factory implements ParticleProvider<AbyssSlashOptions> {
        private final SpriteSet sprites;
        public Factory(SpriteSet sprites) { this.sprites = sprites; }
        @Override
        public Particle createParticle(AbyssSlashOptions options,ClientLevel level,
                                       double x,double y,double z,
                                       double sx,double sy,double sz) {
            return new AbyssSlashParticle(level,x,y,z,sprites,options);
        }
    }
}
