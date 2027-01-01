package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.monster.ai.Action;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A bounded tracking snapshot. Marks are locked on the server before the first damage window. */
public record DragonCast(Action action,long start,int phase,long seed,List<Mark> marks) {
    public static final DragonCast NONE=new DragonCast(Action.FIREBALL,-1,1,0,List.of());
    public enum Shape { STRIKE, COLUMN, BEAM, VORTEX, WAVE, ORB, LINK }
    public record Mark(Shape shape,Vec3 from,Vec3 to,int fire,int until,float radius,int crystal) {}

    public DragonCast { marks=List.copyOf(marks); }

    public static final StreamCodec<RegistryFriendlyByteBuf,DragonCast> CODEC=StreamCodec.of(
            (buf,cast)->{
                buf.writeEnum(cast.action);buf.writeLong(cast.start);buf.writeByte(cast.phase);
                buf.writeLong(cast.seed);buf.writeVarInt(cast.marks.size());
                for (var mark:cast.marks) {
                    buf.writeEnum(mark.shape);buf.writeVec3(mark.from);buf.writeVec3(mark.to);
                    buf.writeVarInt(mark.fire);buf.writeVarInt(mark.until);buf.writeFloat(mark.radius);buf.writeVarInt(mark.crystal);
                }
            },DragonCast::read);

    private static DragonCast read(RegistryFriendlyByteBuf buf) {
        Action action=buf.readEnum(Action.class);
        long start=buf.readLong();
        int phase=buf.readUnsignedByte();
        long seed=buf.readLong();
        int count=buf.readVarInt();
        if (count<0 || count>16 || phase<1 || phase>3 || start>=0 && !action.maneuver())
            throw new IllegalArgumentException("Invalid dragon cast");
        var marks=new ArrayList<Mark>(count);
        for (int i=0;i<count;i++) {
            Shape shape=buf.readEnum(Shape.class);
            Vec3 from=buf.readVec3(), to=buf.readVec3();
            int fire=buf.readVarInt(), until=buf.readVarInt();
            float radius=buf.readFloat();
            int crystal=buf.readVarInt();
            if (!Double.isFinite(from.lengthSqr()+to.lengthSqr()) || fire<0 || until<fire || until>320
                    || !(radius>0 && radius<=32) || crystal<0) throw new IllegalArgumentException("Invalid dragon mark");
            marks.add(new Mark(shape,from,to,fire,until,radius,crystal));
        }
        return new DragonCast(action,start,phase,seed,marks);
    }
}
