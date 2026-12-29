package com.bich.shenron.client.renderer.abyssal;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.bich.shenron.ShenronMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.*;
import software.bernie.geckolib.loading.FileLoader;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;

import static com.bich.shenron.client.renderer.abyssal.AbyssalHudState.*;
import static com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip.*;

/** Private upper-body rig. The world renderer's mutable bones and controller are never sampled
 * or modified. Preserve the per-face UV rectangles that vanilla CubeListBuilder cannot express. */
final class AbyssalHudModel {
    static final class Loader extends SimplePreparableReloadListener<AbyssalHudModel> {
        @Override protected AbyssalHudModel prepare(ResourceManager rm, ProfilerFiller profiler) {
            try {
                if (rm.getResource(ResourceLocation.fromNamespaceAndPath("shenronvoid",
                        "textures/gui/abyssal_hud.png")).isEmpty()) return null;
                var geo = FileLoader.loadModelFile(ResourceLocation.fromNamespaceAndPath("shenronvoid","geo/entity/abyssal_warden.geo.json"), rm);
                var anim = FileLoader.loadFile(ResourceLocation.fromNamespaceAndPath("shenronvoid","animations/entity/abyssal_warden.animation.json"), rm);
                return new AbyssalHudModel(BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(
                    GeometryTree.fromModel(geo)), anim.getAsJsonObject("animations"));
            } catch (RuntimeException badPack) {
                ShenronMod.LOGGER.error("Invalid Abyssal HUD resources, using vanilla bar", badPack);
                return null;
            }
        }
        @Override protected void apply(AbyssalHudModel model, ResourceManager rm, ProfilerFiller profiler) {
            AbyssalPose.install(model == null ? null : model.poses);
            AbyssalHudRenderer.install(model);
        }
    }

    // The shipped clips contain both bare vectors and Catmull-Rom 'post' keyframes.
    /** Bake cube pivots, arbitrary rotations and normals once in local bone space. */
    private static final class Face {
        final Vector3f[] points = new Vector3f[4];
        final GeoVertex[] uv;
        final Vector3f normal;
        final boolean reverse;
        Face(GeoQuad quad, Matrix4f cube) {
            normal = cube.transformDirection(new Vector3f(quad.normal())).normalize();
            uv = quad.vertices();
            for (int i=0;i<4;i++) points[i]=cube.transformPosition(new Vector3f(uv[i].position()));
            // Screen Y points down, including for mirrored faces.
            reverse = new Vector3f(points[1]).sub(points[0]).cross(
                new Vector3f(points[2]).sub(points[0])).dot(normal)>0;
        }
    }

    private static final class Bone {
        final Bone parent;
        final String name;

        final Matrix4f matrix = new Matrix4f(), screen = new Matrix4f();
        final float px, py, pz, rx, ry, rz;
        final Face[] faces;
        final float[] opacity;
        Bone(Bone parent, GeoBone geo) {
            this.parent=parent;
            name=geo.getName();
            px=geo.getPivotX(); py=geo.getPivotY(); pz=geo.getPivotZ();
            rx=geo.getRotX(); ry=geo.getRotY(); rz=geo.getRotZ();
            List<Face> built = new ArrayList<>();
            if (!name.equals("hips")) for (GeoCube cube : geo.getCubes()) {
                var p=cube.pivot();
                var r=cube.rotation();
                float x=(float)p.x/16, y=(float)p.y/16, z=(float)p.z/16;
                Matrix4f local = new Matrix4f().translation(x,y,z)
                    .rotateZYX((float)r.z,(float)r.y,(float)r.x).translate(-x,-y,-z);
                for (GeoQuad q : cube.quads()) if (q!=null) built.add(new Face(q,local));
            }
            faces=built.toArray(Face[]::new);
            opacity=new float[faces.length*4];
        }
    }

    private final Bone[] bones;
    private final AbyssalPose poses;
    private final Matrix4f view = new Matrix4f();
    private final Vector3f work = new Vector3f();

    private final float[] channels = new float[9];
    private final Bone core;
    float coreX, coreY;

    AbyssalHudModel(BakedGeoModel model, JsonObject animations) {
        ArrayList<Bone> list = new ArrayList<>();
        for (var root : model.topLevelBones()) collect(root,null,list);
        bones = list.toArray(Bone[]::new);
        core = list.stream().filter(b -> b.name.equals("heart")).findFirst().orElseThrow();
        poses = new AbyssalPose(animations);
    }

    private static void collect(GeoBone geo, Bone parent, List<Bone> out) {
        if (geo.getName().startsWith("leg_")) return;
        Bone bone = new Bone(parent,geo);
        out.add(bone);
        for (GeoBone child : geo.getChildBones()) collect(child,bone,out);
    }

    void pose(Matrix4f gui, AbyssalHudState s) {
        float t=poses.time(s.clip,s.clipTime), old=poses.time(s.previousClip,s.previousTime);
        float wake=Math.max(s.change,s.attack==PHASE ? s.charge : 0);
        float radians=(float)Math.PI/180;
        float lift = 0;
        for (int i=0; i<bones.length; i++) {
            Bone b=bones[i];
            for (int k=0;k<9;k++) {
                float v=poses.sample(s.clip,b.name,k,t);
                channels[k]=s.blend>=1 ? v : lerp(poses.sample(s.previousClip,b.name,k,old),v,s.blend);
            }
            float ry = b.ry - channels[4] * radians;
            float rz = b.rz + channels[5] * radians;
            float rx = b.rx - channels[3] * radians;
            float heartbeat = 1;
            switch (b.name) {
                case "heart" -> heartbeat += s.deathTicks == 0 ? .10f*s.beat : .18f*s.lastBeat;
                case "head" -> rx += .12f*wake + .11f*s.hit;
                case "ribs_l","ribs_r" -> ry += (b.name.equals("ribs_l") ? -1 : 1) * (.16f*wake + .045f*s.beat);
                case "tendril_l_tip","tendril_r_tip" -> rz += sin(s.age*.22f+i)*.032f*s.phase;
            }
            if (b.parent == null) {
                b.matrix.identity();
                lift = Math.max(0, -channels[1]);
            } else b.matrix.set(b.parent.matrix);
            b.matrix.translate((b.px-channels[0])/16, (b.py+channels[1])/16, (b.pz+channels[2])/16)
                    .rotateZYX(rz, ry, rx).scale(channels[6]*heartbeat, channels[7]*heartbeat, channels[8]*heartbeat)
                    .translate(-b.px/16, -b.py/16, -b.pz/16);
        }
        // Track the sternum with the portrait camera. World-sized burrow/root translations
        // would otherwise move the whole model outside the row.
        float zoom=2.18f*(.84f+.16f*smooth(s.age/16)-.08f*s.hit);
        view.scaling(zoom*16,-zoom*16,-zoom*16)
            .rotateY(.10f*sin(s.age*.043f)+.002f*s.angle*(s.beam>0?1:0))
            .rotateX(.32f+.07f*s.hit);
        core.matrix.transformPosition(core.px/16,core.py/16,core.pz/16,work);
        view.transformPosition(work);
        coreX=359 + 2.2f*sin(s.age*.065f);
        coreY=78+16*(1-smooth(s.age/15))-5*s.lift+2*s.hit+9*smooth(s.death/80);
        if (s.attack==EMERGE || s.attack==BURROW || s.attack==ERUPT)
            coreY+=.23f*lift;
        view.setTranslation(coreX-work.x,coreY-work.y,118-work.z);
        for (Bone b:bones) {
            view.mul(b.matrix,b.screen);
            // Feather the lower arms into the ornament instead of cutting the bust at row Y=120.
            int index=0;
            for (Face face:b.faces) for (Vector3f p:face.points) {
                float y=b.screen.m01()*p.x+b.screen.m11()*p.y+b.screen.m21()*p.z+b.screen.m31();
                b.opacity[index++]=smooth((119-y)/14)*smooth(y/7);
            }
            gui.mul(b.screen,b.screen);
        }
    }

    // Full-bright GUI material with a directional key and cool rim on the actual face normals.
    // Depth testing and writes stay enabled between base and glowmask. No global light changes.
    void emit(VertexConsumer out, AbyssalHudState s, boolean emissive) {
        float alpha=s.fade*smooth((s.age-2)/10)*(1-smooth((s.death-81)/16));
        if (alpha<.01f) return;
        for (Bone b:bones) {
            boolean heart=b==core;
            float glow=unit(.54f+.10f*s.phase+.14f*s.beat+.23f*s.charge+s.hit+s.lastBeat+(heart?.16f:0));
            int opacity=(int)(255*alpha*(emissive ? glow*s.dim : 1));
            if (opacity<1) continue;
            for (int fi=0;fi<b.faces.length;fi++) {
                Face f=b.faces[fi];
                Matrix4f m=b.screen;
                m.transformDirection(f.normal,work).normalize();
                if (work.z<=0) continue;
                float key=Math.max(0,-.40f*work.x-.65f*work.y+.65f*work.z);
                float rim=(1-work.z)*(1-work.z);
                float light=emissive ? 1 : (.56f+.55f*key+.18f*rim)*s.dim;
                int r=(int)(255*unit(light*.90f+.25f*s.hit));
                int g=(int)(255*unit(light+.12f*rim));
                int blue=(int)(255*unit(light+.20f*rim+.05f));
                for (int j=0;j<4;j++) {
                    int v=f.reverse?3-j:j;
                    m.transformPosition(f.points[v],work);
                    out.addVertex(work.x,work.y,work.z+(emissive?.008f:0)).setColor(r,g,blue,(int)(opacity*b.opacity[fi*4+v]))
                        .setUv(f.uv[v].texU(),f.uv[v].texV()).setLight(15728880);
                }
            }
        }
    }
}
