package com.bich.shenron.client.renderer.wither;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static com.bich.shenron.client.renderer.wither.WitherHudFrame.*;
import static com.bich.shenron.client.renderer.wither.WitherHudState.*;

/** Only GUI poses and vanilla render types. No global projection, framebuffer or shader changes. */
final class WitherHudRenderer {
    private static final int FULL = LightTexture.FULL_BRIGHT, NONE = OverlayTexture.NO_OVERLAY;
    private static final RenderType SKIN = RenderType.entityTranslucent(texture("wither"), false);
    private static final RenderType BLUE = RenderType.entityTranslucent(texture("wither_invulnerable"), false);
    private static final RenderType FLASH = RenderType.entityTranslucentEmissive(texture("wither_flash"), false);
    private static final RenderType SHINE = RenderType.eyes(texture("wither_glow"));
    private static final RenderType ARMOR = RenderType.entityTranslucentEmissive(texture("wither_armour"), false);
    private static final RenderType FRACTURE = RenderType.dragonExplosionAlpha(texture("wither_exploding"));
    private static final RenderType DECAL = RenderType.entityDecal(texture("wither"));
    private static final RenderType ICE = RenderType.entityDecal(texture("wither_invulnerable"));
    private static final RenderType BEAM = RenderType.text(texture("wither_laser"));
    private static final Quaternionf rotation = new Quaternionf();
    private static final Vector3f core = new Vector3f();
    private static final WitherHudFrame frame = new WitherHudFrame();
    private static final Lens lens = new Lens();
    private static final ItemStack item = net.minecraft.world.item.Items.NETHER_STAR.getDefaultInstance();

    private static ResourceLocation texture(String path) {
        return ResourceLocation.fromNamespaceAndPath("shenronvoid", "textures/entity/guardians/wither/" + path + ".png");
    }

    static void draw(GuiGraphics gui, WitherBoss boss, WitherHudState s, int top, float scale) {
        WitherHudModel model = WitherHudModel.instance;
        if (model == null || s.opacity < .04f) return;
        PoseStack p = gui.pose();
        BufferSource buffers = gui.bufferSource();
        var profile = com.bich.shenron.client.renderer.SharedVfx.Profile.DESTRUCTION;
        int hue = com.bich.shenron.hud.client.BossHudStyle.phaseAccent(
                com.bich.shenron.hud.client.BossHudStyle.accent(profile, .14f + .61f * s.power), profile, s.phaseLight);
        if (s.spawning) hue = mix(0x6ba4ff,0xe2fcff,s.spawn*.54f);
        if (s.dying) hue = mix(hue,0xffefdf,smooth(s.death/102));
        hue = mix(hue,0xffdfed,.57f*s.damage);
        model.pose(s);
        float[] color = RenderSystem.getShaderColor();
        float red = color[0], green = color[1], blue = color[2], alpha = color[3];
        gui.flush();
        gui.enableScissor(0,top,gui.guiWidth(),top+(int)Math.ceil(120*scale));
        p.pushPose();
        try {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            p.translate(gui.guiWidth()*.5f, top + (s.entry-1)*5*scale, 5);
            p.scale(scale,scale,scale);
            p.translate(0,60,0);
            p.mulPose(rotation.rotationX(.14f*(1-s.entry) + .026f*s.damage));
            p.translate(0,-60,0);
            Matrix4f m = p.last().pose();
            lens.center(m,scale);
            frame.start(buffers.getBuffer(MATERIAL),m,s.opacity,hue);
            frame.rails(s);
            buffers.endBatch(MATERIAL);
            p.pushPose();
            try {
                p.translate(0,48+1.2f*s.damage,112);
                float unit = 48*(.92f+.08f*s.entry);
                p.scale(unit,unit,-unit);
                renderBoss(model,p,buffers,s);
                model.base.transformBone(p,model.base.bone("netherStar"));
                p.last().pose().getTranslation(core);
                lens.local(core,scale);
                drawItem(p,buffers,boss,s);
            } finally { p.popPose(); }

            if (s.beam > 0) beam(buffers,m,s);
            frame.start(buffers.getBuffer(MATERIAL),m,s.opacity,hue);
            float strength = s.stunned ? .24f : .82f+.18f*sin(s.constant*.136f)+.5f*s.surge;
            float glow = s.reduced ? .32f : .82f;
            int light = s.dying ? 0xffefdf : 0xffcffa;
            float radius = (48+24*s.surge+122*s.cracks)*(.4f+.6f*s.spawn);
            frame.glow(core.x,core.y,164,radius*1.7f,radius,hue,glow*.45f*strength,false);
            frame.glow(core.x,core.y,165,radius*1.48f,radius*.94f,light,glow*strength*(.45f+s.cracks),true);
            if (s.cracks > 0) frame.glow(core.x,core.y,166,273,93,light,s.cracks*.78f*glow,false);
            frame.ash(s);
            frame.plate(-183,44,73,12,181);
            frame.plate(183,44,73,12,181);
            frame.plate(0,101,s.label.length()>8 ? 100 : 65,11,181);
            buffers.endBatch(MATERIAL);
            if (s.opacity > .12f) {
                label(gui,s.title,-183,44,2.45f,135,tint(0xfff4e7,s.opacity));
                label(gui,s.numbers,183,44,2.42f,136,tint(0xffffff,s.opacity));
                label(gui,s.label,0,101,2.03f,188,tint(mix(hue,0xffffff,.71f),s.opacity));
            }
        } finally {
            p.popPose();
            lens.out = null;
            lens.du = lens.dv = 0;
            lens.rim(0,0,0);
            frame.release();
            gui.flush();
            gui.disableScissor();
            RenderSystem.setShaderColor(red,green,blue,alpha);
        }
    }

    private static void renderBoss(WitherHudModel model, PoseStack p, BufferSource buffers, WitherHudState s) {
        ModelPart root = model.base.root();
        float erosion = s.dying ? clamp((s.death-90)/108) : clamp(((1-s.spawn)*220-60)/180);
        // Trace the silhouette behind the solid faces using the original cutout mask.
        float rim = s.opacity * (1-smooth(erosion*2)) * (s.stunned ? .36f : .82f);
        if (rim > .02f) {
            lens.out = buffers.getBuffer(FLASH);
            lens.rim(-.84f,-1.24f,-64);
            root.render(p,lens,FULL,NONE,tint(s.blue ? 0xbbf5ff : 0xe8d9ff,rim));
            lens.rim(.98f,.68f,-64);
            root.render(p,lens,FULL,NONE,tint(s.blue ? 0x5699ff : 0x9f57ec,rim*.73f));
            lens.rim(0,0,0);
            buffers.endBatch(FLASH);
        }
        if (erosion > 0) {
            // The original dragon-alpha shader writes only surviving texels to depth.
            // Its matching equal-depth decal must use exactly the same projection.
            layer(root,p,buffers,FRACTURE,tint(0xffffff,erosion));
            layer(root,p,buffers,s.blue ? ICE : DECAL,-1);
        } else {
            layer(root,p,buffers,s.blue ? BLUE : SKIN,tint(0xffffff,s.opacity));
        }
        float intact = (1-s.cracks) * smooth(s.spawn*1.32f);
        float strength = s.stunned || s.reduced ? .35f : 1;
        if (s.power*s.armour*intact > .02f) {
            lens.du = Mth.cos(s.constant*.02f)*3;
            lens.dv = s.constant*.01f;
            layer(model.shell.root(),p,buffers,ARMOR,tint(0xd6d2ff,.65f*s.power*s.armour*intact*s.opacity));
            lens.du = lens.dv = 0;
        }
        float shine = strength*intact*s.opacity;
        if (shine > .01f) {
            int color = mix(0, s.blue ? 0xd6ffff : 0xffedff, shine);
            layer(root,p,buffers,SHINE,0xff000000 | color);
        }
        if (!s.reduced && s.flash+s.damage > .01f) layer(root,p,buffers,FLASH,tint(0xffedff,(.7f*s.flash+.29f*s.damage)*intact*s.opacity));
        if (s.recoil[0]+s.recoil[1]+s.recoil[2]+s.laser > .02f && !s.dying && !s.reduced) {
            p.pushPose();
            try {
                model.toHeads(p);
                lens.out = buffers.getBuffer(FLASH);
                for (int i=0; i<3; i++) {
                    float kick = Math.max(s.recoil[i], i==0 ? s.laser*.46f : 0);
                    if (kick > .01f) model.skull[i].render(p,lens,FULL,NONE,
                            tint(s.dangerous[i] && s.recoil[i]>0 ? 0x459fff : 0xffedff,kick*.9f*s.opacity));
                }
                buffers.endBatch(FLASH);
            } finally { p.popPose(); }
        }
    }

    private static void layer(ModelPart root, PoseStack p, BufferSource buffers, RenderType type, int color) {
        lens.out = buffers.getBuffer(type);
        root.render(p,lens,FULL,NONE,color);
        buffers.endBatch(type);
    }

    private static void drawItem(PoseStack p, BufferSource buffers, WitherBoss boss, WitherHudState s) {
        float size = (.22f+.78f*smooth(s.spawn*1.6f))*(1.46f+.22f*s.surge+.53f*s.cracks)*s.opacity;
        if (s.stunned) size *= .66f;
        p.scale(-size,-size,size);
        p.translate(0,-.18f,0);
        var renderer = Minecraft.getInstance().getItemRenderer();
        var baked = renderer.getModel(item,boss.level(),null,boss.getId());
        renderer.render(item, ItemDisplayContext.GROUND,false,p,buffers,FULL,NONE,baked);
        buffers.endBatch();
    }

    // Project the core beam onto both rails, using the real pitch, relative yaw and hit distance.
    private static void beam(BufferSource buffers, Matrix4f m, WitherHudState s) {
        // Square-root falloff keeps a short blocked beam visible beside the star.
        float length = 258 * Mth.sqrt(clamp(s.beam / Math.max(1,s.range)));
        float fall = sin(s.laserPitch*Mth.DEG_TO_RAD)*14;
        float pan = sin(s.yaw[0]*Mth.DEG_TO_RAD)*.14f;
        VertexConsumer out = buffers.getBuffer(BEAM);
        float t = (s.constant*.15f)%1;
        for (int side=-1;side<=1;side+=2) {
            float end = core.x + side*length*(1+side*pan);
            float y = core.y+fall*length/258;
            for (int i=0;i<2;i++) {
                float w = i==0 ? 5.8f : 1.9f;
                int c = tint(i==0 ? 0x94acff : 0xffffff,s.opacity*(i==0 ? .61f : 1));
                beamVertex(out,m,core.x,core.y-side*w,0,t,c);
                beamVertex(out,m,core.x,core.y+side*w,1,t,c);
                beamVertex(out,m,end,y+side*w,1,t+length/45,c);
                beamVertex(out,m,end,y-side*w,0,t+length/45,c);
            }
        }
        buffers.endBatch(BEAM);
    }

    private static void beamVertex(VertexConsumer out, Matrix4f m, float x, float y, float u, float v, int c) {
        out.addVertex(m,x,y,151).setColor(c).setUv(u,v).setLight(FULL);
    }

    private static void label(GuiGraphics gui, String text, float x, float y, float size, int max, int color) {
        var font = Minecraft.getInstance().font;
        int w = font.width(text);
        float sc = Math.min(size,max/(float)Math.max(1,w));
        var p = gui.pose();
        p.pushPose();
        try {
            p.translate(x,y,205);
            p.scale(sc,sc,sc);
            gui.drawString(font,text,-w/2,-4,color,true);
        } finally { p.popPose(); }
    }

    /** Local perspective divide after bone transforms, before the orthographic GUI pass.
     * Preserve z for occlusion and the original normal, light, UV and overlay channels. */
    private static final class Lens implements VertexConsumer {
        private VertexConsumer out;
        private float cx, cy, cz, focal, du, dv, dx, dy, dz, scale;
        private final Vector3f center = new Vector3f();
        void center(Matrix4f m, float scale) {
            this.scale = scale;
            m.transformPosition(0,60,112,center);
            cx=center.x; cy=center.y; cz=center.z; focal=scale*446;
        }
        void rim(float x, float y, float z) { dx=scale*x; dy=scale*y; dz=scale*z; }
        void local(Vector3f v, float scale) {
            v.set((v.x-cx)/scale,60+(v.y-cy)/scale,(v.z-cz)/scale+112);
        }
        // The wing cubes occupy v=97..128 in both BetterWither models. Compress just
        // their depth into the gap between the backlight and the recessed health well.
        @Override public void addVertex(float x,float y,float z,int color,float u,float v,
                                        int overlay,int light,float nx,float ny,float nz) {
            float k=focal/(focal+cz-z);
            float depth = v >= 97f/128f ? cz - 102*scale + (z-cz+dz)*.038f : z+dz;
            out.addVertex(cx+(x-cx)*k+dx,cy+(y-cy)*k+dy,depth,color,u+du,v+dv,overlay,light,nx,ny,nz);
        }
        @Override public VertexConsumer addVertex(float x,float y,float z) {
            float k=focal/(focal+cz-z);
            out.addVertex(cx+(x-cx)*k+dx,cy+(y-cy)*k+dy,z+dz);
            return this;
        }
        @Override public VertexConsumer setColor(int r,int g,int b,int a) { out.setColor(r,g,b,a); return this; }
        @Override public VertexConsumer setUv(float u,float v) { out.setUv(u+du,v+dv); return this; }
        @Override public VertexConsumer setUv1(int a,int b) { out.setUv1(a,b); return this; }
        @Override public VertexConsumer setUv2(int a,int b) { out.setUv2(a,b); return this; }
        @Override public VertexConsumer setNormal(float x,float y,float z) { out.setNormal(x,y,z); return this; }
    }
}
