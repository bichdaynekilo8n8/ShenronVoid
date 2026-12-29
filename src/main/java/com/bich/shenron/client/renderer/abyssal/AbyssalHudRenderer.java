package com.bich.shenron.client.renderer.abyssal;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import com.bich.shenron.world.altar.CovenantClientConfig;
import org.joml.Matrix4f;

import static com.bich.shenron.client.renderer.abyssal.AbyssalHudState.*;
import static com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip.*;

/** 718 x 120 design space. The paired gauges both measure the same health fraction,
 * draining from the outer stones towards the heart. Z ranges are disjoint except within the rig. */
final class AbyssalHudRenderer {
    private static final class Materials {
        static final RenderType ATLAS = material("gui/abyssal_hud");
        static final RenderType SKIN = material("entity/abyssal_warden");
        static final RenderType GLOW = material("entity/abyssal_warden_glowmask");
        private static RenderType material(String path) {
            return RenderType.text(ResourceLocation.fromNamespaceAndPath("shenronvoid","textures/"+path+".png"));
        }
    }
    private static AbyssalHudRenderer current;
    static void install(AbyssalHudModel model) { current = model == null ? null : new AbyssalHudRenderer(model); }
    static boolean ready() { return current != null; }

    private static final int WHITE=0xffffff;
    private final AbyssalHudModel model;
    private final Matrix4f matrix=new Matrix4f();
    private VertexConsumer out;
    private float cx, cy;
    private int soul;
    AbyssalHudRenderer(AbyssalHudModel model) { this.model=model; }

    static void draw(GuiGraphics g, AbyssalHudState s, Component title, int top, float scale) {
        PoseStack stack=g.pose();
        int screen=g.guiWidth();
        float[] c=RenderSystem.getShaderColor();
        float cr=c[0],cg=c[1],cb=c[2],ca=c[3];
        g.flush();
        g.enableScissor(0,top,screen,top+(int)Math.ceil(120*scale));
        stack.pushPose();
        try {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            stack.translate((screen-718*scale)*.5f,top,2);
            stack.scale(scale,scale,scale);
            current.prepare(stack.last().pose(),s);
            MultiBufferSource.BufferSource buffers=g.bufferSource();
            // GuiGraphics.flush disables depth during submission. End only our four batches
            // directly so the jaw, ribs, heart and glowmask correctly occlude one another.
            current.back(buffers.getBuffer(Materials.ATLAS),s);
            buffers.endBatch(Materials.ATLAS);
            current.model.emit(buffers.getBuffer(Materials.SKIN),s,false);
            buffers.endBatch(Materials.SKIN);
            current.model.emit(buffers.getBuffer(Materials.GLOW),s,true);
            buffers.endBatch(Materials.GLOW);
            current.front(buffers.getBuffer(Materials.ATLAS),s);
            buffers.endBatch(Materials.ATLAS);
            current.labels(g,stack,s,title);
            g.flush();
        } finally {
            current.out=null;
            stack.popPose();
            g.disableScissor();
            RenderSystem.setShaderColor(cr,cg,cb,ca);

        }
    }

    void prepare(Matrix4f gui, AbyssalHudState s) {
        float shake=CovenantClientConfig.REALITY_SHAKE.get() && !s.reduced ? (s.attack==SLAM || s.attack==LAND || s.attack==ERUPT ? 2.4f : .9f)*s.impact : 0;
        matrix.set(gui).translate(shake*sin(s.t*2.7f),
            shake*cos(s.t*2.5f)-s.lift*3,0);
        model.pose(matrix,s);
        cx=model.coreX;
        cy=model.coreY;
        soul = com.bich.shenron.hud.client.BossHudStyle.phaseAccent(
                mix(soulColor(s.fromPhase), soulColor(s.phase), s.phaseMix),
                com.bich.shenron.client.renderer.SharedVfx.Profile.ABYSSAL, s.change);
    }

    private static int soulColor(int phase) {
        return switch (phase) { case 2 -> 0x00f5e1; case 3 -> 0xd1ffff; default -> 0x008d91; };
    }

    void back(VertexConsumer vc,AbyssalHudState s) {
        out=vc;
        float a=s.fade, wake=smooth(s.age/13), split=smooth((s.death-82)/17);
        int tint=mix(0x445a6a,WHITE,s.dim*warm(s));
        float power=unit(.38f+.11f*s.phase+.11f*(1-s.ratio)+.25f*s.beat+.25f*s.charge+s.change+s.hit+s.lastBeat);
        glow(359,58,302,115,1,soul,.34f*a*power);
        quad(295,0,128,121,2,230,360,128,128,WHITE,a);
        for (int side=-1;side<=1;side+=2) {
            float start=359+side*(52*(1-wake)+26*split);
            float y=7*(1-wake)+split*8;
            float sway=sin(s.age*.105f+side)*2.6f+(s.phase-1)*1.4f;
            float tendril=smooth((s.age-3)/13);
            quad(start+side*(216+124*tendril),y+3+sway+15*(1-tendril),-side*124*tendril,60,3,
                0,360,124,60,tint,a*tendril);
            if (split == 0) {
                float outer = start + side * 359;
                quad(outer,y,-side*359,120,5,0,0,359,120,tint,a);
                quad(outer,y,-side*359,120,7,0,240,359,120,soul,a*s.dim*power);
            }
            // Crack boundaries separate the armor into eight independent fragments on death.
            for(int i=0;i<8;i++) {
                float u=i*45, width=i==7?44:45;
                float delta=split*(9+17*sin(7.3f*i+side));
                float fy=y+delta+split*i;
                float x=start+side*(359-u+split*(8-i)*3);
                if (split > 0) {
                    quad(x,fy,-side*width,120,5,u,0,width,120,tint,a);
                    quad(x,fy,-side*width,120,7,u,240,width,120,soul,a*s.dim*power);
                }
                float crack=Math.max(s.fracture, s.attack==EMERGE ? pulse(s.t,0,65) : 0);
                float reveal=unit(crack*9-(7-i)*.90f) * (.44f+.56f*Math.max(s.hit,split));
                quad(x,fy,-side*width,120,14,u,120,width,120,mix(soul,WHITE,s.hit),a*reveal);
            }
            float inner=start+side*71;
            float fill=smooth((s.age-7)/15);
            float w=fill*226*s.ratio;
            if (split==0) {
                float trail=fill*226*s.trail;
                if (trail>w) strip(inner,side,y,trail,72,9,0xffc591,a);
                if (w>.05f) {
                    int v=(s.phase-1)*24;
                    float scroll=s.flow%256;
                    int col=mix(0x314359,s.phase==3 ? 0x96d7ff : s.phase==2 ? 0x8aefff : WHITE,s.dim);
                    if (s.phaseMix < 1) {
                        quad(inner,56+y,side*w,16,10,368+scroll,(s.fromPhase-1)*24,w,16,col,a);
                        quad(inner,56+y,side*w,16,11,368+scroll,v,w,16,col,a*s.phaseMix);
                    } else quad(inner,56+y,side*w,16,10,368+scroll,v,w,16,col,a);
                    if (s.hit>0) strip(inner,side,y,w,24,12,WHITE,a*s.hit*.72f);
                    float head=inner+side*w;
                    glow(head,64+y,29,38,12,soul,a*(.65f+.3f*s.beat)*s.dim);
                    quad(head-1.2f,56+y,2.4f,16,13,767,140,2,4,WHITE,a);
                    for(int i=0;i<3;i++) {
                        float u=(s.age*.025f+i*.33333f)%1;
                        float x=inner+side*(w*u);
                        glow(x,64+y,45,13,12,WHITE,.58f*a*sin(u*3.14159f));
                        sprite(x,61+y+sin(u*10)*3,10,10,13,752,128,32,32,WHITE,a*sin(u*3.14159f));
                    }
                }
            }
        }
        glow(cx,cy,136,86,18,soul,(.48f+.3f*s.charge)*a);
        if(s.attack==BURROW) {
            for(int i=0;i<4;i++) {
                float x=54+((s.t*9+i*143)%610);
                glow(x,86+4*sin(x*.1f),96,20,20,soul,a*.89f);
            }
        }
    }

    private void strip(float x,int side,float y,float w,int v,int z,int color,float alpha) {
        quad(x,56+y,side*w,16,z,368,v,w,16,color,alpha);
    }

    void front(VertexConsumer vc,AbyssalHudState s) {
        out=vc;
        float a=s.fade, t=s.t;
        if (s.reduced) a *= .58f;
        float flash=unit(s.charge*.65f+s.hit+s.change+s.impact*.38f+s.lastBeat);
        float beat=s.deathTicks>0?s.lastBeat:s.beat;
        float radius=28+10*beat+22*flash;
        float glow=a*s.dim*smooth((s.age-6)/12);
        glow(cx,cy,radius*2,radius*1.7f,225,soul,glow*(.33f+.065f*s.phase+.33f*flash));
        glow(cx,cy,radius*.68f,radius*.76f,226,0xaaffff,glow*(.42f+.4f*beat+.15f*flash));
        if(flash>0) sprite(cx,cy,17+flash*45,15+flash*15,227,752,128,32,32,WHITE,glow*flash);
        quad(308,39+18*smooth((s.death-80)/20),102,80,229,128,360,102,80,WHITE,a);
        // Each accent reads the server's last executed tick, including chained/aborted states.
        switch(s.attack) {
            case EMERGE, AWAKEN -> { eruption(s,t,0,54); wave(t-62,18,a); }
            case ROAR -> { wave(t-18,13,a); wave(t-22,16,a*.75f); }
            case SWIPE -> { slash(t-12,1,a); slash(t-26,-1,a); }
            case REND, REND_REVERSE -> slash((1-s.impact)*9,s.attack == REND_REVERSE ? -1 : 1,a*s.impact);
            case FISSURE, ENCLOSURE -> eruption(s,(1-s.impact)*9,0,11);
            case BARRAGE -> wave((1-s.impact)*11,13,a*s.impact);
            case CASCADE -> shock((1-s.impact)*10,13,a*s.impact);
            case HEART -> {
                glow(cx,cy,66,50,240,soul,a*(s.charge*.42f+s.impact*.54f));
                wave((1-s.impact)*17,18,a*s.impact);
            }
            case SLAM -> { shock(t-24,16,a); eruption(s,t,24,11); }
            case SONIC -> {
                if(t<32) ring(cx,cy,78-48*s.charge,64-38*s.charge,a*s.charge);
                if(s.cue>0) { wave(t-32,12,a); wave(t-35,10,a); }
            }
            case ECHO -> {
                wave(t-20,20,a); wave(t-23,20,a*.65f);
                if(s.cue>0) wave(t-44,6,a);
            }
            case SPIKES -> {
                if(s.cue>0) for(int i=0;i<14;i++) {
                    float u=t-(s.cue==2 ? 28 : 20+i);
                    float h=smooth(u/4)*(1-smooth((u-7)/7))*(22+12*sin(i*4f));
                    if(h>0) for(int j=-1;j<=1;j+=2)
                        quad(352+j*(65+16*i),82-h,14,h,232,784,128,32,64,WHITE,a);
                }
            }
            case SEIZE -> {
                float hold=smooth((t-4)/6)*(1-smooth((t-(s.cue>0?40:11))/8));
                for(int j=-1;j<=1;j+=2)
                    quad(cx+j*(115-65*hold),51,-j*34,39,232,864,128,64,64,WHITE,a*hold);
                if(s.cue==2) slash(t-40,1,a);
            }
            case BURROW -> shock(t-15,14,a*.64f);
            case ERUPT -> { eruption(s,t,10,16); shock(t-18,12,a); }
            case BEAM -> {
                if(s.beam>.1f) {
                    float dx=s.angle/50*288*unit(s.beam/26);
                    float dy=18-s.slope*.55f;
                    float end=cx+dx;
                    beam(cx,cy,end,cy+dy,11,soul,.85f*a);
                    beam(cx,cy,end,cy+dy,4,WHITE,a);
                    glow(end,cy+dy,42,38,240,0xdfffff,a);
                } else if(t<30) ring(cx,cy,95-66*s.charge,68-40*s.charge,a*s.charge);
            }
            case STAGGER -> glow(cx,cy,50,28,230,0x06192c,a*.54f);
            case PHASE -> { wave(t-20,18,a); shock(t-25,18,a); eruption(s,t,20,21); }
            case LEAP -> shock(t-10,13,a*.72f);
            case LAND -> { shock(t,12,a); wave(t,18,a); eruption(s,t,0,13); }
            case TOTEMS -> {
                for(int i=0;i<6;i++) sprite(133+i*90+(i>=3?2:0),92,16,16,233,368+i*32,406,32,32,soul,a*smooth(t/11)*(1-smooth((t-34)/6)));
                for(int i=0;i<s.cue;i++) {
                    float h=43*smooth((t-16)/5)*(1-smooth((t-33)/7));
                    float x=i==2?cx:(i==0?80:638);
                    sprite(x,98-h/2,30,h,234,816,128,48,64,WHITE,a);
                }
            }
            case HARVEST -> {
                for(int i=0;i<s.cue;i++) {
                    float turn=(t-10)*.22f+6.283185f*i/s.cue;
                    float launch=unit((t-40-5*i)/8);
                    float orbit=1-smooth((t-20)/21)*.68f;
                    float r=orbit*96+launch*155;
                    float x=cx+cos(turn)*r, y=cy+sin(turn+t*.05f)*24*orbit;
                    sprite(x,y,27,27,237,624,128,64,64,WHITE,a*smooth((t-10)/6)*(1-launch));
                }
            }
            case GRASP -> {
                if(s.cue!=0) for(int j=-1;j<=1;j+=2) {
                    float trigger=smooth((t-12)/8)*(1-smooth((t-50)/10));
                    float h=(s.cue & 2) != 0 ? 44*smooth((t-34)/4) : 0;
                    if ((s.cue & 1) != 0) quad(cx+j*48,78,j*220,30,233,368,344,320,56,WHITE,a*trigger);
                    sprite(cx+j*239,99-h*.5f,43,h,234,864,128,64,64,WHITE,a*trigger);
                }
            }
        }
        if (!s.reduced) particles(s);
        if(!s.reduced && s.death>78) {
            glow(cx,cy,148,72,244,0xabffff,s.lastBeat*.89f);
            wave(s.death-96,4,a);
        }
    }

    private void particles(AbyssalHudState s) {
        boolean dying=s.death>72;
        int n=dying?PARTICLES:8+4*s.phase+10;
        for(int i=0;i<n;i++) {
            float r=s.seed[i], k=s.seed[(i+17)%PARTICLES];
            float life=dying ? unit((s.death-72-9*k)/19) : (r+s.time/(25+31*k))%1;
            float x=46+k*626+sin(i+s.time*.12f)*6;
            float y=96-life*(34+56*r);
            if(dying) {
                x=lerp(x,cx,(i%3==0?1:0))+life*(r-.5f)*96;
                y=80+(k-.5f)*24-(22+54*r)*life;
            }
            float size=(i%4==0?11:4)+4*k;
            float readability=unit((y-38)/14)*unit(8+4*s.phase+10*s.charge-i);
            int u=dying && i%3==1 ? 688 : i%4==0?720:752;
            sprite(x,y,size,size,242,u,128,32,32,i%2==0?WHITE:soul,
                sin(life*3.14159f)*(dying?1:s.fade*.78f*readability)*s.dim);
        }
    }

    private void eruption(AbyssalHudState s,float t,float at,float duration) {
        if(t<at || t>at+duration) return;
        for(int i=0;i<18;i++) {
            float p=(t-at)/duration;
            float x=45+624*s.seed[i], y=90-64*p*s.seed[i+18];
            sprite(x,y,9,15,239,688,128,32,32,WHITE,s.fade*(1-p));
        }
    }
    private void wave(float elapsed,float duration,float a) {
        if(elapsed<0 || elapsed>=duration) return;
        float p=elapsed/duration;
        ring(cx,cy,25+636*p,14+66*p,a*(1-p));
    }
    private void shock(float elapsed,float duration,float a) {
        if(elapsed<0 || elapsed>=duration) return;
        float p=elapsed/duration;
        ring(359,83,55+625*p,15+23*p,a*(1-p));
        glow(359,83,682*p,22,237,soul,a*(1-p));
    }
    private void ring(float x,float y,float w,float h,float a) {
        sprite(x,y,w,h,236,496,128,128,128,soul,a);
    }
    private void slash(float elapsed,int side,float a) {
        if(elapsed<0 || elapsed>=9) return;
        float p=elapsed/9;
        quad(359+side*(440*p-370),47,side*300,47,237,368,264,320,48,0xe5ffff,a*(1-p));
    }
    private void beam(float x,float y,float ex,float ey,float w,int rgb,float alpha) {
        float dx=ex-x,dy=ey-y,len=(float)Math.sqrt(dx*dx+dy*dy);
        if(len<.01f) return;
        float nx=-dy*w/len, ny=dx*w/len;
        int color=argb(rgb,alpha);
        vertex(x-nx,y-ny,238,368,312,color);
        vertex(x+nx,y+ny,238,368,344,color);
        vertex(ex+nx,ey+ny,238,688,344,color);
        vertex(ex-nx,ey-ny,238,688,312,color);
    }
    private void glow(float x,float y,float w,float h,int z,int rgb,float alpha) {
        sprite(x,y,w,h,z,368,128,128,128,rgb,alpha);
    }
    private void sprite(float x,float y,float w,float h,int z,int u,int v,int sw,int sh,int rgb,float a) {
        quad(x-w*.5f,y-h*.5f,w,h,z,u,v,sw,sh,rgb,a);
    }
    private void quad(float x,float y,float w,float h,int z,float u,float v,float sw,float sh,int rgb,float a) {
        if (a<.01f || h<=0 || w==0) return;
        if (w<0) { x+=w; w=-w; u+=sw; sw=-sw; }
        int color=argb(rgb,a);
        vertex(x,y,z,u,v,color); vertex(x,y+h,z,u,v+sh,color);
        vertex(x+w,y+h,z,u+sw,v+sh,color); vertex(x+w,y,z,u+sw,v,color);
    }
    private void vertex(float x,float y,float z,float u,float v,int color) {
        Matrix4f m=matrix;
        out.addVertex(m.m00()*x+m.m10()*y+m.m20()*z+m.m30(),m.m01()*x+m.m11()*y+m.m21()*z+m.m31(),
            m.m02()*x+m.m12()*y+m.m22()*z+m.m32()).setColor(color).setUv(u/1024,v/512)
            .setLight(15728880);
    }

    private void labels(GuiGraphics g, PoseStack p, AbyssalHudState s, Component title) {
        float a=s.fade*smooth((s.age-5)/9);
        if(a<.05f) return;
        Font font=Minecraft.getInstance().font;
        label(g,p,font,title,177,25,186,2.14f,argb(0xe5faf4,a));
        label(g,p,font,LABELS[s.phase],490,26,98,1.85f,argb(mix(soul,WHITE,.3f),a));
        label(g,p,font,s.health,601,26,114,1.88f,argb(0xe8fcf7,a));
        if (s.skill != null) {
            g.fill(72,84,282,111,argb(0x020a10,.78f*a));
            label(g,p,font,s.skill,177,86,198,1.38f,argb(mix(soul,WHITE,.56f),a));
            if (s.charge > .025f) {
                g.fill(98,104,256,108,argb(0x17243f,a*.82f));
                g.fill(98,105,98+(int)(158*unit(s.charge)),107,argb(soul,a*.9f));
            }
            if (s.direction != 0)
                label(g,p,font,s.direction < 0 ? SWEEP_LEFT : SWEEP_RIGHT,177,110,140,1.02f,argb(soul,a*.88f));
        }
    }
    private static void label(GuiGraphics g,PoseStack p,Font f,Component text,int x,int y,int width,float size,int color) {
        int pixels=f.width(text);
        float k=Math.min(size,(float)width/Math.max(1,pixels));
        p.pushPose();
        try {
            p.translate(x-k*pixels*.5f,y+(size-k)*4,260);
            p.scale(k,k,1);
            g.drawString(f,text,0,0,color,true);
        } finally { p.popPose(); }
    }
    private static final Component SWEEP_LEFT = Component.translatable("hud.shenronvoid.abyssal.sweep_left");
    private static final Component SWEEP_RIGHT = Component.translatable("hud.shenronvoid.abyssal.sweep_right");
    private static float warm(AbyssalHudState s) { return .35f+.65f*smooth(s.age/15); }
    private static int argb(int rgb,float a) { return ((int)(255*unit(a))<<24)|rgb; }
    private static int mix(int a,int b,float f) {
        return (int)lerp(a>>16,b>>16,f)<<16 | (int)lerp(a>>8&255,b>>8&255,f)<<8 | (int)lerp(a&255,b&255,f);
    }
}
