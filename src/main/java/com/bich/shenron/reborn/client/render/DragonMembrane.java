package com.bich.shenron.reborn.client.render;

import java.util.IdentityHashMap;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.*;

/** Deform only the thin skin strips. Original vertices, rigid ribs and texture coordinates stay intact. */
final class DragonMembrane {
    private final IdentityHashMap<GeoCube,Panel> panels=new IdentityHashMap<>();
    private final Panel[] ordered;
    private final float[] pressure={Float.NaN,Float.NaN};

    DragonMembrane(GeoBone[] bones) {
        for(GeoBone bone:bones) {
            String name=bone.getName();
            if(!name.startsWith("membrane_") && !name.startsWith("wing_end_")) continue;
            int side=name.endsWith("_left")?0:1;
            double lo=Math.abs(bone.getPivotX());
            double hi=name.startsWith("membrane_inner")?43.2:name.startsWith("membrane_mid")?74.4:
                    name.startsWith("membrane_outer")?168:251.2;
            for(var cube:bone.getCubes()) if(cube.rotation().lengthSqr()==0 && cube.size().y<.5)
                panels.put(cube,new Panel(cube,side,lo,hi));
        }
        ordered=panels.values().toArray(Panel[]::new);
    }

    void update(float left,float right) {
        if(left==pressure[0] && right==pressure[1]) return;
        pressure[0]=left; pressure[1]=right;
        for(Panel p:ordered) p.apply(pressure[p.side]);
    }

    GeoCube sample(GeoCube cube) {
        Panel panel=panels.get(cube);
        return panel==null?cube:panel.skin;
    }

    private static final class Panel {
        final int side;
        final GeoCube skin;
        final float[] base,flex;
        final GeoVertex[] points;
        final Vector3f edge=new Vector3f(),normal=new Vector3f();
        Panel(GeoCube cube,int side,double lo,double hi) {
            this.side=side;
            var quads=cube.quads().clone();
            int size=0;
            for(GeoQuad q:quads) if(q!=null) size+=q.vertices().length;
            base=new float[size]; flex=new float[size]; points=new GeoVertex[size];
            int n=0;
            for(int i=0;i<quads.length;i++) {
                var q=quads[i];
                if(q==null) continue;
                var vertices=q.vertices().clone();
                for(int k=0;k<vertices.length;k++) {
                    var src=vertices[k];
                    var pos=new Vector3f(src.position());
                    vertices[k]=points[n]=new GeoVertex(pos,src.texU(),src.texV());
                    double u=Math.clamp((Math.abs(pos.x)*16-lo)/(hi-lo),0,1);
                    double depth=Math.clamp((pos.z*16+11.4)/74,0,1);
                    // Zero value and slope at the shared spars, zero displacement on the leading edge.
                    flex[n]=(float)(16*u*u*(1-u)*(1-u)*depth*.36);
                    base[n++]=pos.y;
                }
                quads[i]=new GeoQuad(vertices,new Vector3f(q.normal()),q.direction());
            }
            skin=new GeoCube(quads,cube.pivot(),cube.rotation(),cube.size(),cube.inflate(),cube.mirror());
        }
        void apply(float amount) {
            for(int n=0;n<points.length;n++) points[n].position().y=base[n]-amount*flex[n];
            for(GeoQuad q:skin.quads()) if(q!=null) {
                var v=q.vertices();
                v[1].position().sub(v[0].position(),edge);
                v[2].position().sub(v[0].position(),normal);
                edge.cross(normal);
                if(edge.lengthSquared()>1e-12f) {
                    if(edge.dot(q.normal())<0) edge.negate();
                    q.normal().set(edge.normalize());
                }
            }
        }
    }
}
