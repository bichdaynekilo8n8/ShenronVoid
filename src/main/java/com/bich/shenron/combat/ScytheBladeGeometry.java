package com.bich.shenron.combat;

import com.google.gson.JsonParser;
import net.minecraft.world.phys.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Cached collision solids from the actual blade cubes, never the haft, eye or floating decorations. */
public final class ScytheBladeGeometry {
    private record Box(Vec3 center,Vec3 half) { }
    private static final List<Box> BOXES=load();
    private static final AABB BOUNDS=bounds();
    private static AABB bounds(){
        AABB result=null;
        for(Box b:BOXES){var box=new AABB(b.center.subtract(b.half),b.center.add(b.half));result=result==null?box:result.minmax(box);}
        return Objects.requireNonNull(result,"Blade has no collision cubes");
    }
    private ScytheBladeGeometry(){ }
    private static List<Box> load(){
        String path="/assets/shenronvoid/geo/entity/shenron_abyss_requiem.geo.json";
        try(var stream=Objects.requireNonNull(ScytheBladeGeometry.class.getResourceAsStream(path),path);
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)){
            var bones=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            List<Box> out=new ArrayList<>();
            for(var entry:bones){var bone=entry.getAsJsonObject();String name=bone.get("name").getAsString();
                if(!name.equals("main_blade")&&!name.equals("main_blade_edge"))continue;
                for(var cubeEntry:bone.getAsJsonArray("cubes")){
                    var cube=cubeEntry.getAsJsonObject();var p=cube.getAsJsonArray("origin");var s=cube.getAsJsonArray("size");
                    if(cube.has("rotation"))throw new IllegalStateException("Update Skill 32 collider for rotated blade cubes");
                    Vec3 half=new Vec3(s.get(0).getAsDouble()/32,s.get(1).getAsDouble()/32,s.get(2).getAsDouble()/32);
                    Vec3 c=ScythePose.nativePoint(p.get(0).getAsDouble()+half.x*16,p.get(1).getAsDouble()+half.y*16,p.get(2).getAsDouble()+half.z*16);
                    out.add(new Box(c,half));
                }
            }
            return List.copyOf(out);
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    public static int cubeCount(){return BOXES.size();}
    public static boolean intersects(ScythePose.Frame frame,AABB target){
        Vec3 center=frame.local(target.getCenter());
        double[] b={(target.maxX-target.minX)/(2*frame.scale()),(target.maxY-target.minY)/(2*frame.scale()),(target.maxZ-target.minZ)/(2*frame.scale())};
        var m=frame.rotation();
        double[][] r={{m.m00(),m.m01(),m.m02()},{m.m10(),m.m11(),m.m12()},{m.m20(),m.m21(),m.m22()}};
        double[][] abs=new double[3][3];for(int i=0;i<3;i++)for(int j=0;j<3;j++)abs[i][j]=Math.abs(r[i][j])+1e-9;
        double hx=abs[0][0]*b[0]+abs[0][1]*b[1]+abs[0][2]*b[2],hy=abs[1][0]*b[0]+abs[1][1]*b[1]+abs[1][2]*b[2],hz=abs[2][0]*b[0]+abs[2][1]*b[1]+abs[2][2]*b[2];
        if(center.x+hx<BOUNDS.minX||center.x-hx>BOUNDS.maxX||center.y+hy<BOUNDS.minY||center.y-hy>BOUNDS.maxY||center.z+hz<BOUNDS.minZ||center.z-hz>BOUNDS.maxZ)return false;
        double[] t=new double[3],a=new double[3];
        for(Box box:BOXES){
            t[0]=center.x-box.center.x;t[1]=center.y-box.center.y;t[2]=center.z-box.center.z;
            a[0]=box.half.x;a[1]=box.half.y;a[2]=box.half.z;boolean separated=false;
            for(int i=0;i<3&&!separated;i++)if(Math.abs(t[i])>a[i]+b[0]*abs[i][0]+b[1]*abs[i][1]+b[2]*abs[i][2])separated=true;
            for(int j=0;j<3&&!separated;j++)if(Math.abs(t[0]*r[0][j]+t[1]*r[1][j]+t[2]*r[2][j])>b[j]+a[0]*abs[0][j]+a[1]*abs[1][j]+a[2]*abs[2][j])separated=true;
            for(int i=0;i<3&&!separated;i++)for(int j=0;j<3&&!separated;j++){
                int u=(i+1)%3,v=(i+2)%3,k=(j+1)%3,l=(j+2)%3;
                if(Math.abs(t[v]*r[u][j]-t[u]*r[v][j])>a[u]*abs[v][j]+a[v]*abs[u][j]+b[k]*abs[i][l]+b[l]*abs[i][k])separated=true;
            }
            if(!separated)return true;
        }
        return false;
    }
}
