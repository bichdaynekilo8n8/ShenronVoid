package com.bich.shenron.combat;

import com.bich.shenron.client.renderer.ShadowOpacity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShadowOpacityTest {
    @Test void everyAnimatedVertexAndLayerStaysBelowHalfOpacity() {
        var sink=new Probe();
        var buffers=ShadowOpacity.translucent(type->sink);
        for(int alpha=0;alpha<=255;alpha++) {
            var vertex=buffers.getBuffer(null);
            assertSame(vertex,vertex.addVertex(1,2,3).setColor(20,40,60,alpha)
                    .setUv(.2F,.4F).setUv1(1,2).setUv2(240,240).setNormal(0,1,0));
            assertEquals(20,sink.red);assertEquals(40,sink.green);assertEquals(60,sink.blue);
            assertTrue(sink.alpha<=102);
            if(alpha>1)assertTrue(sink.alpha<alpha*.5F);
            assertEquals(1,sink.x);assertEquals(2,sink.y);assertEquals(3,sink.z);
        }
    }

    private static final class Probe implements VertexConsumer {
        int red,green,blue,alpha;float x,y,z;
        public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}
        public VertexConsumer setColor(int r,int g,int b,int a){red=r;green=g;blue=b;alpha=a;return this;}
        public VertexConsumer setUv(float u,float v){return this;}
        public VertexConsumer setUv1(int u,int v){return this;}
        public VertexConsumer setUv2(int u,int v){return this;}
        public VertexConsumer setNormal(float x,float y,float z){return this;}
    }
}
