package com.bich.shenron.client.renderer.layer;

import com.bich.shenron.client.model.ShenronGiantSwordGeoModel;
import com.bich.shenron.combat.ShenronSwordRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtil;

/** One attachment for both sizes. The origin of the sword geometry IS the middle of its hilt. */
public abstract class ShenronSwordHeldLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    protected record Frame(float time,float opacity) { }
    private static final ShenronGiantSwordGeoModel MODEL=new ShenronGiantSwordGeoModel();
    private final DeferredBoneRender deferred;
    protected ShenronSwordHeldLayer(GeoRenderer<T> renderer, DeferredBoneRender deferred) {
        super(renderer);
        this.deferred = deferred;
    }
    protected abstract Frame frame(T entity,float partial);
    @Override public void renderForBone(PoseStack stack,T entity,GeoBone bone,RenderType type,
            MultiBufferSource buffers,VertexConsumer buffer,float partial,int light,int overlay) {
        if(!"giant_sword_grip".equals(bone.getName()))return;
        Frame frame=frame(entity,partial);
        if(frame==null||frame.opacity()<=0)return;
        float formation=(float)ShenronSwordRules.formation(frame.time());
        if(formation<=0)return;
        stack.pushPose();
        RenderUtil.translateToPivotPoint(stack,bone);
        stack.translate(ShenronSwordRules.GRIP_SIDE_OFFSET_PIXELS / 16, 0,
                ShenronSwordRules.GRIP_DEPTH_OFFSET_PIXELS / 16);
        // A closed fist's local -Y is the weapon axis in this rig. All motion
        // comes from the wrist/arm chain: no extra animated pitch or yaw here.
        stack.mulPose(Axis.XP.rotationDegrees(180));
        // Put the sharp edges in the sagittal swing plane, rather than striking
        // with the broad rune face. Shared by Shenron and the giant shadow.
        stack.mulPose(Axis.YP.rotationDegrees(ShenronSwordRules.BLADE_ROLL_DEGREES));
        float size=(float)ShenronSwordRules.WEAPON_SCALE*(.18F+.82F*formation);
        stack.scale(size,size,size);
        int alpha=Math.round(255*frame.opacity()*formation);
        deferred.enqueue(stack, pose -> {
            var baked=MODEL.getBakedModel(ShenronGiantSwordGeoModel.MODEL);
            RenderType body=RenderType.entityTranslucent(ShenronGiantSwordGeoModel.TEXTURE);
            drawBlade(baked, pose, buffers, entity, body, partial, overlay, (alpha<<24)|0xFFFFFF);
            RenderType glow=RenderType.entityTranslucentEmissive(ShenronGiantSwordGeoModel.GLOW);
            drawBlade(baked, pose, buffers, entity, glow, partial, overlay, (Math.round(alpha*.65F)<<24)|0xFFFFFF);
        });
        stack.popPose();
    }

    private void drawBlade(BakedGeoModel model, PoseStack grip, MultiBufferSource buffers, T entity,
                           RenderType type, float partial, int overlay, int color) {
        // The captured hand matrix already includes entity scale and yaw. A full
        // GeckoLib reRender applies both a second time, rotating the blade off axis.
        VertexConsumer vertices = buffers.getBuffer(type);
        for (GeoBone root : model.topLevelBones())
            getRenderer().renderRecursively(grip, entity, root, type, buffers, vertices,
                    true, partial, 0xF000F0, overlay, color);
    }
}
