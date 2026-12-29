package com.bich.shenron.client.renderer;

import com.bich.shenron.world.fracture.FracturePacket.Effect;
import com.bich.shenron.world.fracture.FracturePacket.Kind;
import com.bich.shenron.world.fracture.RelicEnergy;
import com.bich.shenron.world.fracture.RelicVisualPath;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import static com.bich.shenron.world.fracture.FractureTimeline.smooth;

final class RelicResonanceRenderer {
    private static final Vec3 UP = SkillMeshes.UP;

    private RelicResonanceRenderer() {}

    private static LivingEntity boss(ClientLevel level,Effect e) {
        if(e.link()!=null && level.getEntity(e.actorId()) instanceof LivingEntity boss && boss.isAlive()
                && boss.getUUID().equals(e.link().boss())) return boss;
        return null;
    }

    static Vec3 core(ClientLevel level,Effect e,float partial) {
        var actor=boss(level,e);
        if(actor!=null) return GuardianAwakeningVfx.socketPoint(actor,e.energy(),0,partial);
        if (RelicPreview.owns(e)) return e.origin().add(0, 2.3, 0);
        return e.energy()==RelicEnergy.ETERNITY ? e.origin().add(0,3.1,0) : null;
    }

    static void draw(ClientLevel level,Effect e,Object[] lanes,Vec3 hand,double age,double continuous,double gain,float partial,
                     boolean reduced, RelicEnergyRender ribbons) {
        if(e.energy()==null || e.link()==null || (!RelicPreview.owns(e) && level.dimension()!=e.energy().realm())) return;
        Vec3 body=core(level,e,partial);
        if(body==null) return;
        var style=RelicCinematics.look(e.energy());
        var visual=RelicEnergyRender.Profile.of(e.energy());
        boolean target=e.kind()==Kind.RELIC_TARGET, dragon=e.energy()==RelicEnergy.ETERNITY;
        double materialize=smooth(continuous,0,20);
        double fade=target ? 1-smooth(age,32,48) : 1-smooth(age,192,200);
        double power=materialize*fade*gain;
        double pulse=reduced ? .78 : .71+.19*Math.pow(Math.max(0,Math.sin(continuous*(dragon?.13:.24))),3);
        double size=(dragon?.94:.40)*ribbons.nearScale(body);
        style.model(lanes[0],body,UP,size,size*1.27,size,power*pulse,continuous);
        ribbons.veil(visual,body,size*1.67,power*.33,continuous);
        if(target) {
            RelicCinematics.ground(level,style,lanes[1],e.origin(),dragon?5.6:1.62,power*.47,age);
            return;
        }
        double connection=RelicVisualPath.channelTravel(age,false);
        double charge=smooth(age,20,55);
        double ramp=smooth(age,101,141);
        double bloom=smooth(age,174,196);
        Vec3 direction=body.subtract(hand).normalize();
        double local=ribbons.nearScale(hand);
        style.model(lanes[2],hand.add(direction.scale(.14)),direction,(.10+charge*.12)*local,.17*local,.12*local,
                power*charge*.65*local,age);
        if(connection<.001) return;
        Vec3 head=RelicVisualPath.channelHead(e.energy(), hand, body, age);
        double width=(.092+.069*charge+.061*bloom)*(dragon?1.46:1);
        channel(ribbons,e.energy(),hand,body,connection,width,power*(.81+.16*bloom),age);
        if (age < 108) {
            Vec3 tangent = head.subtract(RelicVisualPath.channelHead(e.energy(),hand,body,age-2));
            double headGlow = power * (1 - smooth(age, 98, 108));
            style.model(lanes[4],head,tangent,width*1.5,width*2.1,width*1.5,headGlow,age);
            ribbons.veil(visual,head,width*2.5,headGlow*.47,age);
        }
        var boss=boss(level,e);
        if(ramp>.005) {
            int branchCount=e.energy()==RelicEnergy.DESTRUCTION?3:dragon?4:3;
            for(int i=0;i<branchCount;i++) {
                int slot=e.energy()==RelicEnergy.DESTRUCTION?1+i:dragon?2+i:i+1;
                var at=boss==null ? body.add((i-1.5)*2.8,.9+(i&1),1.7-i)
                        : GuardianAwakeningVfx.socketPoint(boss,e.energy(),slot,partial);
                Vec3 tip=RelicVisualPath.channelPoint(e.energy(),body,at,ramp);
                channel(ribbons,e.energy(),body,at,ramp,width*(dragon?.67:.57),power*ramp*.72,age+i*3);
                double branchCore=width*ribbons.nearScale(tip);
                style.model(lanes[10+i],tip,UP,branchCore*1.37,branchCore*1.51,branchCore*1.37,power*ramp*.63,age+i);
            }
        }
        if(age>138) {
            double wave=(age-138)%22;
            RelicCinematics.ground(level,style,lanes[16],e.origin(),size*(1.2+wave*.18),
                    power*smooth(age,138,155)*(1-smooth(wave,11,22))*.67,age);
        }
        if(bloom>.01) style.model(lanes[19],body,UP,size*(1+bloom*.74),size*1.35,size*(1+bloom*.74),power*bloom*.71,age);
    }

    static void channel(RelicEnergyRender ribbons, RelicEnergy energy, Vec3 from, Vec3 to,
                        double progress, double width, double gain, double age) {
        if (progress < .002 || from.distanceToSqr(to) < .002) return;
        ribbons.stream(RelicEnergyRender.Profile.of(energy), t -> RelicVisualPath.channelPoint(energy,from,to,t*progress),
                width,gain,age,true);
    }
}
