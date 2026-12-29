package com.bich.shenron.client.renderer.abyssal;

import com.bich.shenron.world.fracture.abyssal.*;

import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class ShriekerTotemRenderer extends GeoEntityRenderer<ShriekerTotem> {
   public ShriekerTotemRenderer(Context context) {
      super(context, new DefaultedEntityGeoModel(ResourceLocation.fromNamespaceAndPath("shenronvoid", "shrieker_totem")));
      this.shadowRadius = 0.6F;
      this.addRenderLayer(new AutoGlowingGeoLayer(this));
   }

   @Override
   public void render(ShriekerTotem totem,float yaw,float partial,com.mojang.blaze3d.vertex.PoseStack pose,
                      net.minecraft.client.renderer.MultiBufferSource buffers,int light) {
      super.render(totem,yaw,partial,pose,buffers,light);
      if (!com.bich.shenron.client.renderer.CinematicRenderPipeline.mainView() || !totem.isAlive()) return;
      double tick = totem.level().getGameTime()+partial;
      double age = tick-totem.chargeTick();
      var at = totem.getPosition(partial);
      var asset = com.bich.shenron.client.renderer.SkillMeshes.Asset.WARDEN_SCULK;
      var priority = com.bich.shenron.client.renderer.SkillMeshes.Priority.CUE;
      double summon = Math.max(0,1-totem.tickCount/22d);
      double charge = totem.chargeTick() < 0 || age < 0 ? 0 :
            age < 6 ? age/6 : Math.max(0,1-(age-6)/12);
      com.bich.shenron.client.renderer.SkillMeshes.ground(asset,totem.getUUID(),at.add(0,.04,0),
            1.48,1.48,.31+.37*Math.max(summon,charge),tick,priority);
      if (charge > 0) com.bich.shenron.client.renderer.SkillMeshes.model(
            com.bich.shenron.client.renderer.SkillMeshes.Asset.WARDEN_SPORE,
            new com.bich.shenron.client.renderer.SkillMeshes.Key(totem.getUUID(),totem.chargeTick(),1),
            at.add(0,1.06,0),new net.minecraft.world.phys.Vec3(0,1,0),.9,1.1,.9,charge*.7,age,priority);
   }

   protected float getDeathMaxRotation(ShriekerTotem animatable) {
      return 0.0F;
   }
}
