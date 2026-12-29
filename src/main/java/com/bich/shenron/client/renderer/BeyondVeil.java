package com.bich.shenron.client.renderer;

import com.bich.shenron.world.altar.CovenantClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import static com.bich.shenron.client.renderer.FractureAssets.*;
import static com.bich.shenron.client.renderer.FractureAssets.Film.*;
import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

/** Miniatures only. No world lookup beyond the client's current collision field. */
final class BeyondVeil {
    private static final String[] ISLANDS={"moss_0","moss_1","moss_2"};
    private BeyondVeil() {}

    static void window(PoseStack p,Vec3 center,Vec3 viewer,double time,double gain,double size,boolean detail,double eyes) {
        if(gain<.004 || size<=0) return;
        Vec3 d=viewer.subtract(center).normalize();
        var rotation=new Quaternionf().rotationY((float)Math.atan2(d.x,d.z)).rotateX((float)-Math.asin(d.y));
        p.pushPose();
        try {
            p.translate(center.x,center.y,center.z);
            p.mulPose(rotation);
            float scale=(float)size;
            p.scale((float)(size*(.06+.94*gain)),scale,scale);
            baked(p,"abyss",gain,0xffffff);
            baked(p,"rim",gain*.97,0xe7d6ff);
            double drift=.033*Math.sin(time*.021)*(1-eyes);
            piece(p,"presence",new Vec3(drift,.09+.014*Math.cos(time*.018),.068),
                    .51,.19*Math.sin(time*.016),drift,gain*(.53+.31*eyes),0x231734);
            double parallax=Math.clamp(d.x*.07+d.z*.05,-.08,.08);
            for(int i=0;i<(detail ? 3 : 2);i++) {
                double z=.052+i*.052;
                Vec3 q=new Vec3((i==1?.15:i==2?-.16:-.09)+parallax*i*.42,
                        -.26+.088*i+Math.sin(time*.025+i)*.023,z);
                piece(p,ISLANDS[i],q,.12+i*.038,.52*i+time*.0018,.025,gain*.91,0xbeb2dd);
            }
            for(int i=0;i<(detail?13:6);i++) {
                double u=(i*.619+time*.004)%1;
                piece(p,"amethyst",new Vec3((i%2==0?1:-1)*(.272+.05*Math.sin(i+time*.016)),
                        .78*u-.39,.06+.035*Math.sin(i)),.086,time*.036+i,i*.73,gain*Math.sin(Math.PI*u),0xdeccff);
            }
            if(eyes>.001) {
                p.translate(0,.082,.115);
                p.scale(.52f,(float)(eyes*.57),.52f);
                baked(p,"gaze",gain*eyes,0xffc6e9);
                p.translate(.022*Math.sin(time*.13),-.021*smooth(eyes,0,.85),.048);
                baked(p,"pupils",gain*eyes,0xffefff);
            }
        } finally { p.popPose(); }
        sprite(p,MIST,center.add(d.scale(size*.19)),size*.87,size*.34,.03,time*.07,
                gain*(.34-.24*eyes),0x6a508e);
        sprite(p,NEBULA,center.add(d.scale(size*.03)),size*.77,size*1.1,time*.003,time*.071,gain*.24,0x746ca9);
        if (detail && CovenantClientConfig.REALITY_DISTORTION.get())
            sprite(p,LENS,center,size*1.23,size*1.54,.12,time*.16,gain*.22,0xa28dc9);
    }
}
