package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.FlightPose;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Objects;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Numeric FK of the ranged attack mask. No renderer, client cache or live model on the server. */
public final class DragonSockets {
    private static final String[] CHAIN={"flight_control","bank_control","chest","neck1","neck2","neck3",
            "neck4","neck5","head","fx_mouth","fx_crystal","fx_throat"};
    private static final Vec3[] PIVOTS=new Vec3[CHAIN.length];
    private static final EnumMap<Action,DragonCurve[]> TRACKS=new EnumMap<>(Action.class);
    public static final double MODEL_Z=-1;
    private static JsonObject asset(String path) throws IOException {
        try(var stream=Objects.requireNonNull(DragonSockets.class.getResourceAsStream("/assets/betterenderdragon/"+path));
            var reader=new InputStreamReader(stream,StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
    static {
        try {
            var geo=asset("geo/entity/better_ender_dragon.geo.json");
            for(var entry:geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")) {
                var bone=entry.getAsJsonObject();
                for(int i=0;i<CHAIN.length;i++) if(CHAIN[i].equals(bone.get("name").getAsString())) {
                    var v=bone.getAsJsonArray("pivot");
                    PIVOTS[i]=new Vec3(-v.get(0).getAsDouble()/16,v.get(1).getAsDouble()/16,v.get(2).getAsDouble()/16);
                }
            }
            var clips=asset("animations/entity/better_ender_dragon.animation.json").getAsJsonObject("animations");
            for(Action action:Action.values()) {
                if (!action.maneuver() && action!=Action.FIREBALL && action!=Action.LASER
                        && action!=Action.PLASMA && action!=Action.BITE) continue;
                var bones=clips.getAsJsonObject("animation.better_ender_dragon."+action.key).getAsJsonObject("bones");
                var curves=new DragonCurve[9];
                for(int i=2;i<=8;i++) {
                    var keys=bones.getAsJsonObject(CHAIN[i]).getAsJsonObject("rotation");
                    var c=new DragonCurve(keys.size());
                    int k=0;
                    for(var e:keys.entrySet()) {
                        var v=e.getValue();
                        if(v.isJsonObject()) v=v.getAsJsonObject().get("post");
                        c.time[k]=Double.parseDouble(e.getKey())*20;
                        c.value[k++]=-Math.toRadians(v.getAsJsonArray().get(0).getAsDouble());
                    }
                    c.prepare(false);
                    curves[i]=c;
                }
                TRACKS.put(action,curves);
            }
        } catch(IOException e) { throw new ExceptionInInitializerError(e); }
    }
    public enum Socket { MOUTH, CRYSTAL, THROAT }
    public static Vec3 offset(FlightPose p, Action action, double age, double elevation, Socket socket) {
        var curves=TRACKS.get(action);
        var transform=new Matrix4d().rotateY(-Math.toRadians(p.yaw())).translate(0,0,MODEL_Z);
        double tilt=Math.clamp(elevation-p.pitch(),-42,36);
        for(int i=0;i<=(socket==Socket.THROAT?7:8);i++) {
            var joint=PIVOTS[i];
            double share=i<3 ? 0 : FlightPose.share(i-3);
            double pitch=i==0 ? Math.toRadians(p.pitch()) : i==1 ? 0 : curves[i].at(age);
            if(action!=Action.BITE && action!=Action.ECLIPSE_DIVE) pitch+=share*(Math.toRadians(tilt)-curves[2].at(age));
            double yaw=action==Action.BITE || action==Action.ECLIPSE_DIVE ? 0 : -share*Math.toRadians(p.look());
            transform.translate(joint.x,joint.y,joint.z)
                    .rotateZYX(Math.toRadians(p.bank())*(i==1?1:-.9*share),yaw,pitch)
                    .translate(-joint.x,-joint.y,-joint.z);
        }
        Vec3 tip=PIVOTS[9+socket.ordinal()];
        var result=transform.transformPosition(new Vector3d(tip.x,tip.y,tip.z));
        return new Vec3(result.x,result.y,result.z);
    }
}
