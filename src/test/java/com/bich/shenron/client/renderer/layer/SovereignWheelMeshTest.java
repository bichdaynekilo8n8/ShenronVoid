package com.bich.shenron.client.renderer.layer;

import org.junit.jupiter.api.Test;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import static com.bich.shenron.client.renderer.layer.SovereignWheelMesh.*;
import static org.junit.jupiter.api.Assertions.*;

class SovereignWheelMeshTest {
    private static final class Sample implements Sink {
        int count;
        long alpha;
        double minZ=Double.POSITIVE_INFINITY,maxZ=-1,radius;
        @Override public void vertex(float x,float y,float z,int argb) {
            count++;
            alpha+=argb>>>24;
            minZ=Math.min(minZ,z);
            maxZ=Math.max(maxZ,z);
            radius=Math.max(radius,Math.hypot(x,y-HEIGHT));
        }
    }
    private static Sample frame(double t,int quality,double distance) {
        Sample s=new Sample();
        Motion clock=new Motion();
        clock.sample(70,t,false);
        draw(s,clock,t,distance*distance,quality,0,1.5,-7);
        return s;
    }
    @Test void staggeredOpeningAndRelease() {
        assertEquals(0,frame(OPEN,2,10).count);
        assertTrue(unfold(242,2)>unfold(242,1));
        assertTrue(unfold(242,1)>unfold(242,0));
        assertTrue(frame(245,2,10).radius<frame(SETTLE,2,10).radius);
        for(int j=0;j<3;j++) assertEquals(1,unfold(SETTLE,j));
        assertTrue(frame(380,2,10).alpha<frame(400,2,10).alpha/2);
        assertEquals(frame(-1,2,10).count,frame(400,2,10).count);
    }
    @Test void invisibleOpeningShardsNeverEnterTheShaderBuffer() {
        assertEquals(0,frame(OPEN+.001,2,10).count);
        assertEquals(frame(240,2,10).count,frame(240.001,2,10).count);
        assertTrue(frame(243,2,10).count>frame(240,2,10).count);
        assertEquals(0,frame(-1,2,95.99).count);
    }
    @Test void counterRotationAndSpeedOrder() {
        double outer=angle(0,1)-angle(0,0),middle=angle(1,1)-angle(1,0),inner=angle(2,1)-angle(2,0);
        assertTrue(outer>0 && middle<0 && inner>-middle && -middle>outer);
    }
    @Test void changingPowerIsContinuousAndIndependentOfFrameRate() {
        Motion a=new Motion(),b=new Motion();
        a.sample(799,399,false);
        a.sample(800,-1,false);
        b.sample(800,400,false);
        assertEquals(b.time,a.time,1e-6);
        double initial=a.time;
        a.sample(800,-1,true);
        assertEquals(initial,a.time);
        for(int j=1;j<=120;j++) a.sample(800+j/4.0,-1,true);
        b.sample(830,-1,true);
        assertEquals(b.time,a.time,1e-7);
        assertTrue(a.time-initial>60 && a.charge>.99);
        a.sample(860,-1,false);
        assertTrue(a.charge<.01);
    }
    @Test void everyVertexStaysBehindTheBackPlate() {
        for(int tick=218;tick<=1024;tick+=4) {
            Motion m=new Motion();
            double cinematic=tick<=400 ? tick : -1;
            m.sample(tick,cinematic,tick>480);
            Sample s=new Sample();
            draw(s,m,cinematic,128,2,0,1,-6);
            assertEquals(0,s.count%4);
            if (s.count==0) continue;
            assertTrue(s.minZ>.74 && s.maxZ<1.42 && s.radius<1.51,"geometry at "+tick);
        }
    }
    @Test void cameraFacingBackKeepsTheBodyVisible() {
        assertEquals(1,clearance(0,1,.8,0,1,-7));
        assertTrue(clearance(0,1,.8,0,1,7)<.08);
        assertEquals(1,clearance(1.1,1,.8,0,1,7));
        assertEquals(1,clearance(0,2.8,.8,0,1,7));
    }
    @Test void anchorInheritsTranslationTiltScaleAndSpin() {
        for(int i=0;i<360;i+=7) {
            Matrix4f body=new Matrix4f().translate(1.2f,4,-2).rotateY((float)Math.toRadians(i))
                    .scale(1.2f).translate(0,.75f,0).rotateX(.41f).rotateZ(.2f).translate(0,-.75f,0);
            Vector3f back=body.transformDirection(new Vector3f(0,0,1)).normalize();
            Vector3f plate=body.transformPosition(new Vector3f(0,1.2F,3.33F/16));
            draw((x,y,z,color) -> assertTrue(body.transformPosition(new Vector3f(x,y,z))
                    .sub(plate).dot(back)>0),new Motion(),-1,100,1,0,1,-6);
        }
    }
    @Test void qualityCeilingDistanceFadeAndQuadBudgets() {
        Sample hi=frame(-1,2,9),mid=frame(-1,2,29),low=frame(-1,2,55);
        assertTrue(hi.count>mid.count && mid.count>low.count);
        assertTrue(hi.count<=6200 && mid.count<=3400 && low.count<=850);
        assertEquals(low.count,frame(-1,0,8).count);
        assertEquals(mid.count,frame(-1,1,8).count);
        assertTrue(frame(-1,2,94).alpha<low.alpha/8);
        assertEquals(0,frame(-1,2,96).count);
        assertEquals(-1,quality(Double.NaN,2));
    }

    @Test void latePartialAndMetadataCannotRewindOrResetTheWheel() {
        Motion m=new Motion();
        m.sample(4899,299.5,false);
        double held=m.time;
        m.sample(4899.2,297.75,false);
        assertEquals(held,m.time);
        assertEquals(299.5,m.cinematic);
        m.sample(5000,400,false);
        m.sample(5000.3,-1,false);
        m.sample(5000.2,-1,false);
        m.sample(Double.NaN,-1,true);
        assertEquals(162.3,m.time,1e-9);
        m.sample(5000.5,-1,false);
        assertEquals(162.5,m.time,1e-9);
        m.sample(1,-1,false);
        m.sample(1.25,-1,false);
        assertEquals(162.75,m.time,1e-9);
    }

    @Test void speedRampMatchesAcrossFixedAndMixedFrameSchedules() {
        int[] rates={15,30,60,144,240};
        for (int i=0;i<=rates.length;i++) {
            Motion single=new Motion(),sampled=new Motion();
            single.sample(1000,400,false);
            sampled.sample(1000,400,false);
            double t=1000;
            for(boolean on:new boolean[]{false,true,false,true,false}) {
                double end=t+40;
                single.sample(end,-1,on);
                for(int j=0;t<end;j++) {
                    double dt=20.0/rates[i==rates.length ? j%rates.length : i];
                    double prev=sampled.time;
                    double next=Math.min(t+dt,end);
                    sampled.sample(next,-1,on);
                    assertTrue(sampled.time>=prev && sampled.time-prev<=2.25*(next-t)+1e-8);
                    t=next;
                }
                assertEquals(single.time,sampled.time,1e-7);
                assertEquals(single.charge,sampled.charge,1e-7);
            }
        }
    }

    private static Vector3f firstPoint(double tick) {
        Motion m=new Motion();
        m.sample(tick,-1,false);
        Vector3f p=new Vector3f();
        draw((x,y,z,argb)->{ if(p.z==0) p.set(x,y,z); },m,-1,100,2,0,1,-7);
        return p;
    }
    @Test void longWorldUptimeAndAngleWrapKeepSubtickPrecision() {
        for (double t:new double[]{1e7,3e7,Math.PI/.006-.004}) {
            double delta=firstPoint(t).distance(firstPoint(t+.008));
            assertTrue(delta>.00005 && delta<.00007,"first stroke shift "+delta);
        }
    }

    @Test void lodDoesNotChatterWhenCameraHoversAtABoundary() {
        Motion m=new Motion();
        assertEquals(2,m.detail(23.9*23.9,2));
        assertEquals(1,m.detail(24*24,2));
        assertEquals(1,m.detail(23.9*23.9,2));
        assertEquals(2,m.detail(22*22,2));
        assertEquals(0,m.detail(48*48,2));
        assertEquals(0,m.detail(47*47,2));
        assertEquals(1,m.detail(46*46,2));
        assertEquals(0,m.detail(1,0));
        assertEquals(-1,m.detail(96*96,2));
    }

    @Test void fadingIsContinuousAtTheSideAndAboveTheShoulders() {
        for(double y=.4;y<2.55;y+=.03) {
            double a=clearance(.8,y,.24,8,1.1,-.00001);
            double b=clearance(.8,y,.24,8,1.1,.00001);
            assertEquals(a,b,1e-4);
        }
    }

    private static final class Quads implements Sink {
        final Vector3f[] v={new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
        final Vector3f u=new Vector3f(),w=new Vector3f();
        int count;
        void check(int a,int b,int c,int d) {
            v[b].sub(v[a],u);
            v[d].sub(v[c],w);
            assertTrue(u.cross(w).lengthSquared()>1e-18f);
        }
        public void vertex(float x,float y,float z,int argb) {
            assertTrue(v[count++&3].set(x,y,z).isFinite());
            if((count&3)==0) {
                check(0,1,0,2);
                check(2,3,2,0);
                check(0,2,1,3);
            }
        }
    }
    @Test void bothTrianglesAndTheShaderQuadNormalAreNondegenerate() {
        for(int q=0;q<3;q++) for(double tick:new double[]{0,123.5,402,1e7}) {
            Motion m=new Motion();
            m.sample(tick,-1,false);
            Quads sink=new Quads();
            draw(sink,m,-1,20,q,0,1,-7);
            assertTrue(sink.count>0);
            assertEquals(0,sink.count%4);
        }
    }
}
