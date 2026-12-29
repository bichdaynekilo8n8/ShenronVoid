package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.client.renderer.GuardianWardenRenderer.Clip;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.Mth;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** Loads authored channels once for both the world rig and the HUD portrait. */
public final class AbyssalPose {
    private static AbyssalPose current;
    private final ClipTrack[] tracks = new ClipTrack[Clip.values().length];

    AbyssalPose(JsonObject animations) {
        for (var clip : Clip.values()) tracks[clip.ordinal()] = new ClipTrack(animations.getAsJsonObject(clip.name));
    }

    static void install(AbyssalPose pose) { current = pose; }
    public static AbyssalPose current() { return current; }
    private static float lerp(float a,float b,float t) { return Mth.lerp(t,a,b); }

    private static final class Track {
        final float[] times, values;
        final boolean[] cubic;
        Track(JsonObject frames) {
            times = new float[frames.size()];
            values = new float[times.length*3];
            cubic = new boolean[times.length];
            int i = 0;
            var keys = new ArrayList<>(frames.entrySet());
            keys.sort(java.util.Comparator.comparingDouble(k -> Double.parseDouble(k.getKey())));
            for (var key : keys) {
                times[i] = Float.parseFloat(key.getKey()) * 20;
                JsonElement v = key.getValue();
                if (v.isJsonObject()) {
                    JsonObject o = v.getAsJsonObject();
                    cubic[i] = o.has("lerp_mode") && "catmullrom".equals(o.get("lerp_mode").getAsString());
                    v = o.get("post");
                }
                JsonArray xyz = v.getAsJsonArray();
                for (int j=0; j<3; j++) values[i*3+j] = xyz.get(j).getAsFloat();
                i++;
            }
        }
        float value(int axis, float t) {
            int end = times.length-1;
            if (t <= times[0]) return values[axis];
            if (t >= times[end]) return values[end*3+axis];
            int l=0, r=end;
            while (r-l>1) {
                int m = (l+r) >>> 1;
                if (t < times[m]) r=m; else l=m;
            }
            float u=(t-times[l])/(times[r]-times[l]), b=values[3*l+axis], c=values[3*r+axis];
            if (!cubic[l]) return lerp(b,c,u);
            float a=values[Math.max(l-1,0)*3+axis], d=values[Math.min(end,r+1)*3+axis];
            return b + .5f*u*((c-a)+u*((2*a-5*b+4*c-d)+u*(3*(b-c)+d-a)));
        }
    }

    private static final class ClipTrack {
        final Map<String,Track[]> bones = new HashMap<>();
        final float length;
        final boolean loop;
        ClipTrack(JsonObject animation) {
            length = animation.get("animation_length").getAsFloat()*20;
            var mode = animation.get("loop");
            loop = mode != null && mode.isJsonPrimitive() && mode.getAsJsonPrimitive().isBoolean() && mode.getAsBoolean();
            String[] names = {"position","rotation","scale"};
            for (var bone : animation.getAsJsonObject("bones").entrySet()) {
                var value = bone.getValue().getAsJsonObject();
                var channels = new Track[3];
                for (int k = 0; k < names.length; k++) if (value.has(names[k]))
                    channels[k] = new Track(value.getAsJsonObject(names[k]));
                bones.put(bone.getKey(),channels);
            }
        }
    }

    float time(Clip clip,float t) {
        var track = tracks[clip.ordinal()];
        return track.loop ? Math.max(0,t)%track.length : Math.clamp(t,0,track.length);
    }

    float sample(Clip clip,String bone,int component,float t) {
        return sample(tracks[clip.ordinal()].bones.get(bone),component,t);
    }

    private static float sample(Track[] channels,int component,float t) {
        var channel = channels == null ? null : channels[component/3];
        return channel == null ? (component >= 6 ? 1 : 0) : channel.value(component%3,t);
    }

    public void apply(GeoBone bone,Clip clip,float age,Clip previous,float previousTime,float blend) {
        var sample = tracks[clip.ordinal()].bones.get(bone.getName());
        var from = tracks[previous.ordinal()].bones.get(bone.getName());
        float t = time(clip,age), old = time(previous,previousTime);
        var bind = bone.getInitialSnapshot();
        if (bind == null) return;
        bone.setPosX(bind.getOffsetX()+mix(sample,from,0,t,old,blend));
        bone.setPosY(bind.getOffsetY()+mix(sample,from,1,t,old,blend));
        bone.setPosZ(bind.getOffsetZ()+mix(sample,from,2,t,old,blend));
        bone.setRotX(bind.getRotX()-Mth.DEG_TO_RAD*mix(sample,from,3,t,old,blend));
        bone.setRotY(bind.getRotY()-Mth.DEG_TO_RAD*mix(sample,from,4,t,old,blend));
        bone.setRotZ(bind.getRotZ()+Mth.DEG_TO_RAD*mix(sample,from,5,t,old,blend));
        bone.setScaleX(bind.getScaleX()*mix(sample,from,6,t,old,blend));
        bone.setScaleY(bind.getScaleY()*mix(sample,from,7,t,old,blend));
        bone.setScaleZ(bind.getScaleZ()*mix(sample,from,8,t,old,blend));
    }

    private static float mix(Track[] now,Track[] from,int c,float t,float old,float blend) {
        float x = sample(now,c,t);
        return blend >= 1 ? x : lerp(sample(from,c,old),x,blend);
    }
}
