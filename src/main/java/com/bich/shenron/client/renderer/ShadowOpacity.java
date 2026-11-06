package com.bich.shenron.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;

/** One alpha multiplier for body, emissive layers and held geometry; no duplicate model pass. */
public final class ShadowOpacity {
    private ShadowOpacity(){ }
    public static MultiBufferSource half(MultiBufferSource source){return type->new Half(source.getBuffer(type));}
    private record Half(VertexConsumer target) implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x,float y,float z){target.addVertex(x,y,z);return this;}
        @Override public VertexConsumer setColor(int r,int g,int b,int a){target.setColor(r,g,b,Math.round(a*.5F));return this;}
        @Override public VertexConsumer setUv(float u,float v){target.setUv(u,v);return this;}
        @Override public VertexConsumer setUv1(int u,int v){target.setUv1(u,v);return this;}
        @Override public VertexConsumer setUv2(int u,int v){target.setUv2(u,v);return this;}
        @Override public VertexConsumer setNormal(float x,float y,float z){target.setNormal(x,y,z);return this;}
    }
}
