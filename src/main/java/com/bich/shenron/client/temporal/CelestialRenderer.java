package com.bich.shenron.client.temporal;

import com.bich.shenron.client.renderer.CinematicRenderPipeline;
import com.bich.shenron.client.renderer.ShaderPackState;
import com.bich.shenron.combat.CelestialAnnihilation;
import com.bich.shenron.combat.CelestialRules;
import com.bich.shenron.client.renderer.ShenronVfxGeometry;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.util.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.*;
import static com.bich.shenron.combat.CelestialRules.*;

/** Skill 33 only. Cached spherical topology, original 512px assets, vanilla materials.
 * All scene ages use the server's world tick, including late join and dimension changes.
 */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class CelestialRenderer {
    private static final ResourceLocation PLANET=ResourceLocation.fromNamespaceAndPath("shenronvoid","textures/effect/celestial_planet.png");
    private static final ResourceLocation PORTAL=ResourceLocation.fromNamespaceAndPath("shenronvoid","textures/effect/celestial_portal.png");
    private static final RenderType PLANET_TYPE=RenderType.entityTranslucent(PLANET);
    // Vanilla albedo under the authored dark 512px fissure map; no new texture asset.
    private static final RenderType ROCK_TYPE=RenderType.entityTranslucent(ResourceLocation.withDefaultNamespace("textures/block/light_gray_concrete.png"));
    private static final RenderType PORTAL_TYPE=RenderType.entityTranslucentEmissive(PORTAL);
    private static final Sphere[] LODS={new Sphere(16,32),new Sphere(24,48),new Sphere(32,64)};
    private static final Vec3[][] FRACTURES=new Vec3[30][9];
    private static final Vec3[] DIRECTIONS=new Vec3[80];
    static {
        for(int i=0;i<DIRECTIONS.length;i++){
            double y=1-2*(i+.5)/DIRECTIONS.length,a=i*2.399963229728653,r=Math.sqrt(1-y*y);
            DIRECTIONS[i]=new Vec3(Math.cos(a)*r,y,Math.sin(a)*r);
        }
        for(int i=0;i<FRACTURES.length;i++){
            Vec3 axis=DIRECTIONS[i*2],side=axis.cross(new Vec3(.31,.89,.17)).normalize();
            Vec3 tangent=side.cross(axis).normalize();
            for(int j=0;j<9;j++){
                double t=j/8D;
                Vec3 p=axis.add(tangent.scale((t-.5)*.62)).add(side.scale(Math.sin(i*13+j*2.1)*.025)).normalize();
                FRACTURES[i][j]=p.scale(1+relief(p.x,p.y,p.z)+.004);
            }
        }
    }
    private CelestialRenderer(){ }
    private static double relief(double x,double y,double z){
        double terrain=.003*Math.sin(x*37+z*13)*Math.sin(y*29-z*19);
        // Deterministic crater bowls and raised rims, baked once into each LOD.
        for(int i=0;i<16;i++){
            double cy=1-2*(i+.5)/16,a=i*2.399963229728653,r=Math.sqrt(1-cy*cy);
            double dx=x-Math.cos(a)*r,dy=y-cy,dz=z-Math.sin(a)*r;
            double d=Math.sqrt(dx*dx+dy*dy+dz*dz),size=.09+(i%4)*.035;
            if(d<size*1.5)terrain+=-.014*Math.exp(-d*d/(size*size*.4))
                    +.009*Math.exp(-Math.pow((d-size)/.025,2));
        }
        return terrain;
    }
    private static final class Sphere {
        final int rows,cols;
        final Vec3[] normal;
        final double[] relief,cloud;
        Sphere(int rows,int cols){
            this.rows=rows;this.cols=cols;normal=new Vec3[(rows+1)*(cols+1)];
            relief=new double[normal.length];cloud=new double[normal.length];
            for(int a=0;a<=rows;a++)for(int b=0;b<=cols;b++){
                double lat=a*Math.PI/rows,lon=b*Math.PI*2/cols;
                Vec3 n=new Vec3(Math.sin(lat)*Math.cos(lon),Math.cos(lat),Math.sin(lat)*Math.sin(lon));
                int i=a*(cols+1)+b;normal[i]=n;relief[i]=CelestialRenderer.relief(n.x,n.y,n.z);
                cloud[i]=.5+.28*Math.sin(n.x*11+n.z*6+Math.sin(n.y*9))
                        +.20*Math.sin(n.y*24+n.x*8+n.z*17);
            }
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(!CinematicRenderPipeline.translucent(e))return;
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=e.getCamera().getPosition();var buffers=mc.renderBuffers().bufferSource();
        var scenes=new ArrayList<>(CelestialAnnihilation.scenes(mc.level));
        if(scenes.isEmpty())return;
        scenes.sort(Comparator.comparingDouble(s->camera.distanceToSqr(Vec3.atCenterOf(s.center()))));
        int drawn=0;
        boolean vanilla = ShaderPackState.backend() == ShaderPackState.Backend.VANILLA;
        float fogStart=RenderSystem.getShaderFogStart(),fogEnd=RenderSystem.getShaderFogEnd();
        var projection=new org.joml.Matrix4f(e.getProjectionMatrix());
        var sorting=RenderSystem.getVertexSorting();
        var sceneProjection=new org.joml.Matrix4f(projection);
        if (vanilla) {
            float near=sceneProjection.perspectiveNear(),far=1600;
            sceneProjection.m22(-(far+near)/(far-near)).m32(-2*far*near/(far-near));
        }
        var skyFrustum=new Frustum(e.getModelViewMatrix(),sceneProjection);
        skyFrustum.prepare(camera.x,camera.y,camera.z);
        buffers.endBatch(ShenronVfxGeometry.SILVER);
        try{
        if (vanilla) {
            RenderSystem.setShaderFogStart(900);
            RenderSystem.setShaderFogEnd(1500);
            RenderSystem.setProjectionMatrix(sceneProjection,sorting);
        }
        for(var scene:scenes){
            double age=now-scene.start();if(age<0||age>=END)continue;
            Vec3 center=Vec3.atCenterOf(scene.center());
            if(Math.hypot(camera.x-center.x,camera.z-center.z)>900)continue;
            if(!skyFrustum.isVisible(new AABB(center.x-240,center.y-260,center.z-240,
                    center.x+240,center.y+560,center.z+240)))continue;
            if(drawn++>=3)break;
            double distance=camera.distanceTo(center.add(0,planetHeight(age),0));
            Sphere mesh=LODS[distance<280?2:distance<540?1:0];
            PoseStack stack=e.getPoseStack();stack.pushPose();
            try{
                stack.translate(center.x-camera.x,center.y-camera.y,center.z-camera.z);
                // Complete each textured batch before acquiring the next material.
                if(portalEnvelope(age)>0)portalTexture(buffers.getBuffer(PORTAL_TYPE),stack,age);
                if(age>=PORTAL_END&&age<IMPACT+8){
                    stack.pushPose();stack.translate(0,planetHeight(age),0);
                    stack.mulPose(Axis.YP.rotation((float)(age*.0023)));
                    planet(buffers.getBuffer(ROCK_TYPE),stack,mesh,age,false);
                    planet(buffers.getBuffer(PLANET_TYPE),stack,mesh,age,true);
                    stack.popPose();
                }
                VertexConsumer out=buffers.getBuffer(ShenronVfxGeometry.SILVER);
                portal(out,stack,age,mesh.cols);
                if(age<PORTAL_END)charge(out,stack,age);
                if(age>=PORTAL_END&&age<IMPACT+8){
                    stack.pushPose();stack.translate(0,planetHeight(age),0);
                    stack.mulPose(Axis.YP.rotation((float)(age*.0023)));
                    Vec3 view=camera.subtract(center.add(0,planetHeight(age),0)).normalize();
                    double a=-age*.0023;
                    view=new Vec3(view.x*Math.cos(a)+view.z*Math.sin(a),view.y,-view.x*Math.sin(a)+view.z*Math.cos(a));
                    atmosphere(out,stack,mesh,age,view);
                    fractures(out,stack,age);
                    stack.popPose();
                }
                if(age>=EMERGENCE_END&&age<IMPACT){
                    double approach=progress(age,EMERGENCE_END,IMPACT);
                    shadow(out,stack,center,106+approach*34,color(.08+.25*approach,0x090511),mesh.cols);
                }
                if(age>=IMPACT)impact(out,stack,mesh,age-IMPACT,camera.subtract(center).normalize());
            }finally{stack.popPose();}
        }
        if(drawn>0){buffers.endBatch(PORTAL_TYPE);buffers.endBatch(ROCK_TYPE);buffers.endBatch(PLANET_TYPE);buffers.endBatch(ShenronVfxGeometry.SILVER);}
        }finally{
            if (vanilla) {
                RenderSystem.setShaderFogStart(fogStart);
                RenderSystem.setShaderFogEnd(fogEnd);
                RenderSystem.setProjectionMatrix(projection,sorting);
            }
        }
    }
    private static void charge(VertexConsumer out,PoseStack stack,double age){
        double energy=smooth(progress(age,0,CHARGE_END));
        ring(out,stack,2+energy*5,.10,0,0,color(.55*energy,0xD9DCFF),48);
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6+age*.024,r=4+energy*6;
            Vec3 p=new Vec3(Math.cos(a)*r,1,Math.sin(a)*r);
            line(out,stack,p,p.scale(.45).add(0,12*energy,0),.05,color(.3*energy,0xAA72ED));
        }
    }
    private static void portalTexture(VertexConsumer out,PoseStack stack,double age){
        double envelope=portalEnvelope(age),radius=170*envelope;
        // Three annular layers form an actual funnel above the opening.
        for(int layer=0;layer<3;layer++)for(int i=0;i<64;i++){
            double a=i*Math.PI/32+age*.002*(layer%2==0?1:-1),b=a+Math.PI/32;
            double inner=radius*(layer==0?.02:.34+layer*.12),outer=radius*(1-layer*.12);
            double y=PORTAL_HEIGHT+layer*8;
            portalVertex(out,stack,Math.cos(a)*inner,y+14,Math.sin(a)*inner,radius,.5,layer,envelope);
            portalVertex(out,stack,Math.cos(a)*outer,y,Math.sin(a)*outer,radius,1,layer,envelope);
            portalVertex(out,stack,Math.cos(b)*outer,y,Math.sin(b)*outer,radius,1,layer,envelope);
            portalVertex(out,stack,Math.cos(b)*inner,y+14,Math.sin(b)*inner,radius,.5,layer,envelope);
        }
    }
    private static void portalVertex(VertexConsumer out,PoseStack stack,double x,double y,double z,
            double radius,double shade,int layer,double envelope){
        textured(out,stack,x,y,z,.5+x/(2*radius),.5+z/(2*radius),0,-1,0,
                (int)(255*envelope*(layer==0?.82:.19)),shade);
    }
    private static void portal(VertexConsumer out,PoseStack stack,double age,int segments){
        double energy=portalEnvelope(age);if(energy<=0)return;
        for(int lane=0;lane<5;lane++){
            double r=(145+lane*6)*energy,y=PORTAL_HEIGHT+lane*3.5;
            ring(out,stack,r,.7+lane*.16,y,age*.004*(lane%2==0?1:-1),color(energy*(.68-lane*.08),lane%2==0?0xB987FF:0xE8EEFF),segments);
        }
        for(int i=0;i<64;i++){
            double a=i*2.39996+age*.002*(1+i%3*.2),r=(24+(i*37%128))*energy;
            Vec3 star=new Vec3(Math.cos(a)*r,PORTAL_HEIGHT+12+Math.sin(i*1.7+age*.009)*12,Math.sin(a)*r);
            octa(out,stack,star,(i%7==0?1.1:.38)*energy,color(energy*.65,i%3==0?0xAD80FF:0xEEF0FF));
        }
        for(int i=0;i<12;i++){
            double a=i*Math.PI/6+age*.001;
            Vec3 p=new Vec3(Math.cos(a)*155*energy,PORTAL_HEIGHT,Math.sin(a)*155*energy);
            Vec3 q=new Vec3(Math.cos(a+.06)*205*energy,PORTAL_HEIGHT+10*Math.sin(i+age*.04),Math.sin(a+.06)*205*energy);
            boundedBolt(out,stack,p,q,i,5,.32,3,color(energy*.6,0xAD82F2));
        }
    }
    private static double planetFade(double age){return 1-smooth(progress(age,IMPACT,IMPACT+8));}
    private static void planet(VertexConsumer out,PoseStack stack,Sphere mesh,double age,boolean detail){
        double radius=PLANET_RADIUS,fade=planetFade(age),heat=progress(age,EMERGENCE_END,IMPACT);
        double spin=age*.0023;
        Vec3 sun=new Vec3(.45*Math.cos(spin)-.55*Math.sin(spin),.70,.45*Math.sin(spin)+.55*Math.cos(spin));
        double clip=Math.acos(Math.clamp((PORTAL_HEIGHT-planetHeight(age))/radius,-1,1))/Math.PI;
        for(int row=0;row<mesh.rows;row++){
            double v0=Math.max(row/(double)mesh.rows,clip),v1=(row+1D)/mesh.rows;
            if(v0>=v1)continue;
            for(int col=0;col<mesh.cols;col++){
                planetVertex(out,stack,mesh,row,col,v0,radius,fade,heat,detail,sun);
                planetVertex(out,stack,mesh,row+1,col,v1,radius,fade,heat,detail,sun);
                planetVertex(out,stack,mesh,row+1,col+1,v1,radius,fade,heat,detail,sun);
                planetVertex(out,stack,mesh,row,col+1,v0,radius,fade,heat,detail,sun);
            }
        }
    }
    private static void planetVertex(VertexConsumer out,PoseStack stack,Sphere mesh,int row,int col,
            double v,double radius,double fade,double heat,boolean detail,Vec3 sun){
        int i=row*(mesh.cols+1)+col;Vec3 n=mesh.normal[i];double terrain=mesh.relief[i];
        if(Math.abs(v-row/(double)mesh.rows)>1e-8){
            double lat=v*Math.PI,lon=col*Math.PI*2/mesh.cols;
            n=new Vec3(Math.sin(lat)*Math.cos(lon),Math.cos(lat),Math.sin(lat)*Math.sin(lon));
        }
        double light=Math.max(0,n.dot(sun));
        double shade=Math.clamp(.23+.67*light+terrain*6+heat*.1,0,1);
        double r=radius*(1+terrain+(detail?.0008:0));
        textured(out,stack,n.x*r,n.y*r,n.z*r,col/(double)mesh.cols,v,n.x,n.y,n.z,
                (int)(255*fade*(detail?.48:1)),shade);
    }
    private static void atmosphere(VertexConsumer out,PoseStack stack,Sphere mesh,double age,Vec3 view){
        double fade=planetFade(age),heat=progress(age,EMERGENCE_END,IMPACT);
        // Shells are omitted until clear of the mouth to avoid showing a phantom sphere above it.
        double emerging=smooth(progress(age,EMERGENCE_END,EMERGENCE_END+12));if(emerging<=0)return;
        shell(out,stack,mesh,PLANET_RADIUS*1.025,fade*emerging*.21,0x8C8FEF,view,0);
        shell(out,stack,mesh,PLANET_RADIUS*1.065,fade*emerging*(.10+heat*.10),heat>.7?0xF1BDFA:0xA173DF,view,0);
        for(int layer=0;layer<2;layer++){
            stack.pushPose();stack.mulPose(Axis.YP.rotation((float)(age*(layer==0?.0015:-.001))));
            shell(out,stack,mesh,PLANET_RADIUS*(1.018+layer*.018),fade*emerging*(.20-layer*.05)*(1-heat*.65),0xC6BDE1,view,1);
            stack.popPose();
        }
        if(heat>0)for(int i=0;i<32;i++){
            Vec3 n=DIRECTIONS[i*2];double pulse=.5+.5*Math.sin(age*.13+i*4.7);
            Vec3 p=n.scale(PLANET_RADIUS*1.02);
            Vec3 q=p.add(n.scale(2+heat*9)).add(0,heat*(12+36*pulse),0);
            line(out,stack,p,q,.25+heat*.45,color(heat*fade*(.18+.28*pulse),i%3==0?0xF5E9FF:0xA77DFA));
        }
    }
    private static void shell(VertexConsumer out,PoseStack stack,Sphere mesh,double radius,double alpha,int rgb,Vec3 view,int cloud){
        for(int row=0;row<mesh.rows;row++)for(int col=0;col<mesh.cols;col++){
            int a=row*(mesh.cols+1)+col,b=a+mesh.cols+1;
            if(cloud==1&&Math.max(Math.max(mesh.cloud[a],mesh.cloud[a+1]),Math.max(mesh.cloud[b],mesh.cloud[b+1]))<.5)continue;
            shellVertex(out,stack,mesh,a,radius,alpha,rgb,view,cloud);
            shellVertex(out,stack,mesh,b,radius,alpha,rgb,view,cloud);
            shellVertex(out,stack,mesh,b+1,radius,alpha,rgb,view,cloud);
            shellVertex(out,stack,mesh,a,radius,alpha,rgb,view,cloud);
            shellVertex(out,stack,mesh,b+1,radius,alpha,rgb,view,cloud);
            shellVertex(out,stack,mesh,a+1,radius,alpha,rgb,view,cloud);
        }
    }
    private static void shellVertex(VertexConsumer out,PoseStack stack,Sphere mesh,int index,double radius,double alpha,int rgb,Vec3 view,int cloud){
        Vec3 n=mesh.normal[index];double mask=cloud==1?smooth((mesh.cloud[index]-.5)*3)
                :.06+Math.pow(1-Math.abs(n.dot(view)),3);
        ShenronVfxGeometry.surface(out.addVertex(stack.last(),(float)(n.x*radius),(float)(n.y*radius),(float)(n.z*radius)).setColor(color(alpha*mask,rgb)));
    }
    private static void fractures(VertexConsumer out,PoseStack stack,double age){
        double spread=progress(age,160,420),fade=planetFade(age);
        for(int i=0;i<FRACTURES.length;i++){
            double reveal=progress(spread,i/(double)FRACTURES.length,(i+9D)/FRACTURES.length);
            for(int j=1;j<9;j++){
                double a=Math.clamp(reveal*9-(j-1),0,1);if(a<=0)break;
                Vec3 p=FRACTURES[i][j-1].scale(PLANET_RADIUS),q=p.lerp(FRACTURES[i][j].scale(PLANET_RADIUS),a);
                if(p.y+planetHeight(age)>PORTAL_HEIGHT||q.y+planetHeight(age)>PORTAL_HEIGHT)continue;
                line(out,stack,p,q,.75,color(fade*.28,0x8A49DB));
                line(out,stack,p,q,.22,color(fade*(.65+.2*Math.sin(age*.05+i)),0xE7DFFF));
                if(j==4&&reveal>.5){
                    double phase=(age*.045+i*.73)%1;
                    Vec3 rock=q.scale(1+phase*.16).add(0,phase*9,0);
                    octa(out,stack,rock,.7*(1-phase),color((1-phase)*fade,0x9A82AD));
                }
            }
        }
    }
    private static void impact(VertexConsumer out,PoseStack stack,Sphere mesh,double age,Vec3 view){
        double wave=progress(age,0,WAVE_END-IMPACT),fade=1-smooth(progress(age,90,160));
        double radius=RADIUS*smooth(wave);
        shell(out,stack,mesh,Math.max(1,radius),.28*Math.pow(1-wave,1.5),0xC3ABFF,view,0);
        for(int i=0;i<3;i++){
            double t=progress(age,i*8,120+i*8),r=RADIUS*(1-Math.pow(1-t,2));
            ring(out,stack,r,2.5-i*.65,.3+i*.6,age*.002,color(fade*(.78-i*.18),i==1?0xA56DFA:0xE6E9FF),mesh.cols*2);
        }
        double column=Math.exp(-age/26)*(1-smooth(progress(age,60,100)));
        cylinder(out,stack,7+12*progress(age,0,25),520,column*.55,0xAE78F5,mesh.cols);
        cylinder(out,stack,3+3*progress(age,0,12),500,column*.8,0xF3EEFF,mesh.cols);
        if(age<8)shell(out,stack,mesh,8+age*8,(1-age/8)*.65,0xFFF8FF,view,0);
        for(int i=0;i<DIRECTIONS.length;i++){
            Vec3 n=DIRECTIONS[i];double speed=1.2+(i%7)*.22;
            Vec3 p=new Vec3(n.x*(8+age*speed),8+age*(1.6+Math.abs(n.y))-.045*age*age,n.z*(8+age*speed));
            double alpha=fade*(1-smooth(progress(age,60+i%20,120+i%20)));
            if(alpha<=0)continue;
            octa(out,stack,p,(1.4+i%4*.5)*(1-progress(age,20,160)),color(alpha*.85,i%5==0?0xD4BDFA:0x473852));
            if(i%3==0)line(out,stack,p,p.add(-n.x*4,3,-n.z*4),.25,color(alpha*.25,0xAB8CE6));
        }
    }
    private static void cylinder(VertexConsumer out,PoseStack stack,double radius,double height,double alpha,int rgb,int segments){
        if(alpha<.002)return;
        for(int i=0;i<segments;i++){
            double a=i*Math.PI*2/segments,b=(i+1)*Math.PI*2/segments;
            Vec3 p=new Vec3(Math.cos(a)*radius,0,Math.sin(a)*radius),q=new Vec3(Math.cos(b)*radius,0,Math.sin(b)*radius);
            tri(out,stack,p,q,p.add(0,height,0),color(alpha,rgb));
            tri(out,stack,q,q.add(0,height,0),p.add(0,height,0),color(alpha,rgb));
        }
    }
    private static void octa(VertexConsumer out,PoseStack stack,Vec3 p,double size,int tint){
        if(size<.01||(tint>>>24)==0)return;
        Vec3 top=p.add(0,size,0),bottom=p.add(0,-size,0);
        Vec3[] rim={p.add(size,0,0),p.add(0,0,size),p.add(-size,0,0),p.add(0,0,-size)};
        for(int i=0;i<4;i++){tri(out,stack,top,rim[i],rim[(i+1)%4],tint);tri(out,stack,bottom,rim[(i+1)%4],rim[i],tint);}
    }
    private static Vec3 shadowPoint(Vec3 origin,double x,double z){
        var level=Minecraft.getInstance().level;if(level==null)return null;
        int bx=(int)Math.floor(origin.x+x),bz=(int)Math.floor(origin.z+z);
        if(!level.hasChunkAt(new net.minecraft.core.BlockPos(bx,(int)origin.y,bz)))return null;
        int y=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,bx,bz);
        return y<=level.getMinBuildHeight()?null:new Vec3(x,y-origin.y+.025,z);
    }
    private static void shadow(VertexConsumer out,PoseStack stack,Vec3 origin,double radius,int tint,int segments){
        Vec3 center=shadowPoint(origin,0,0);if(center==null)return;
        for(int i=0;i<segments;i++){
            double a=i*Math.PI*2/segments,b=(i+1)*Math.PI*2/segments;
            Vec3 p=shadowPoint(origin,Math.cos(a)*radius,Math.sin(a)*radius),q=shadowPoint(origin,Math.cos(b)*radius,Math.sin(b)*radius);
            if(p!=null&&q!=null)tri(out,stack,center,p,q,tint);
        }
    }
    private static void ring(VertexConsumer out,PoseStack stack,double radius,double width,double y,double phase,int tint,int segments){
        if(radius<=width)return;
        for(int i=0;i<segments;i++){
            double a=phase+i*Math.PI*2/segments,b=phase+(i+1)*Math.PI*2/segments;
            Vec3 p=new Vec3(Math.cos(a)*(radius-width),y,Math.sin(a)*(radius-width)),q=new Vec3(Math.cos(a)*(radius+width),y,Math.sin(a)*(radius+width));
            Vec3 r=new Vec3(Math.cos(b)*(radius-width),y,Math.sin(b)*(radius-width)),s=new Vec3(Math.cos(b)*(radius+width),y,Math.sin(b)*(radius+width));
            tri(out,stack,p,q,r,tint);tri(out,stack,q,s,r,tint);
        }
    }
    private static void textured(VertexConsumer out,PoseStack stack,double x,double y,double z,double u,double v,double nx,double ny,double nz,int alpha,double shade){
        int c=(int)(255*Math.clamp(shade,0,1));
        out.addVertex(stack.last(),(float)x,(float)y,(float)z).setColor(c,c,c,alpha).setUv((float)u,(float)v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(stack.last(),(float)nx,(float)ny,(float)nz);
    }
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        double now=mc.level.getGameTime()+e.getPartialTick();
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double t=now-s.start()-IMPACT,d=mc.player.position().distanceTo(Vec3.atCenterOf(s.center()));
            if(t<0||t>120||d>512)continue;
            double amount=1.5*Math.exp(-t/28)*(1-d/512);
            e.setPitch(e.getPitch()+(float)(Math.sin(now*1.7)*amount));e.setYaw(e.getYaw()+(float)(Math.sin(now*1.3)*amount*.6));
        }
    }
    @SubscribeEvent public static void fog(ViewportEvent.ComputeFogColor e){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        for(var s:CelestialAnnihilation.scenes(mc.level)){
            double age=mc.level.getGameTime()+e.getPartialTick()-s.start();
            double distance=mc.player.position().distanceTo(Vec3.atCenterOf(s.center()));
            if(age<0||age>=END||distance>640)continue;
            double fade=1-smooth(progress(age,WAVE_END,END));
            float dark=(float)(.32*smooth(progress(age,CHARGE_END,APPROACH))*fade*(1-distance/640));
            float flash=(float)((age>=IMPACT&&age<IMPACT+5?(1-(age-IMPACT)/5)*.88:0)*(1-distance/640));
            e.setRed((e.getRed()*(1-dark)+.07F*dark)*(1-flash)+flash);
            e.setGreen((e.getGreen()*(1-dark)+.035F*dark)*(1-flash)+flash*.94F);
            e.setBlue((e.getBlue()*(1-dark)+.16F*dark)*(1-flash)+flash);
        }
    }
}
