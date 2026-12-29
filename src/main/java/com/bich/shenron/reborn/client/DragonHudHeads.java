package com.bich.shenron.reborn.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import static com.bich.shenron.reborn.client.DragonHudRenderer.*;
import static com.bich.shenron.reborn.client.DragonHudState.sin;

final class DragonHudHeads {
    private static final RenderType SKIN = RenderType.entityTranslucent(
            ResourceLocation.parse("shenronvoid:textures/gui/dragon_hud/skin.png"), false);
    private static final RenderType EYES = RenderType.entityTranslucentEmissive(
            ResourceLocation.parse("shenronvoid:textures/gui/dragon_hud/eyes.png"), false);
    private static final RenderType ARMOR = RenderType.entityTranslucent(ATLAS, false);
    private static final RenderType LUMINOUS = RenderType.entityTranslucentEmissive(ATLAS, false);
    private static final ModelPart crown = crown();
    private static final ModelPart accents = accents();
    private static final Quaternionf rotation = new Quaternionf();
    private static final Vector3f left = new Vector3f(), right = new Vector3f();
    private static final ModelPart skull = skull();
    private static final ModelPart jaw = skull.getChild("Jaw");

    // Independent HUD mesh. The world renderer never shares these mutable poses.
    private static ModelPart skull() {
        var mesh = new MeshDefinition();
        var head = mesh.getRoot().addOrReplaceChild(
           "Head",
           CubeListBuilder.create().texOffs(590, 543).addBox(-11.0F, -16.3722F, -19.9531F, 23.0F, 9.0F, 15.0F),
           PartPose.ZERO
        );
        head.addOrReplaceChild(
           "cube_r92",
           CubeListBuilder.create().texOffs(286, 673).mirror().addBox(1.0763F, -6.0F, 0.3496F, 5.0F, 6.0F, 14.0F).mirror(false),
           PartPose.offsetAndRotation(23.144F, -14.3722F, 21.0468F, 0.6085F, 0.3717F, -0.0958F)
        );
        head.addOrReplaceChild(
           "cube_r93",
           CubeListBuilder.create().texOffs(286, 673).addBox(-6.0763F, -6.0F, 0.3496F, 5.0F, 6.0F, 14.0F),
           PartPose.offsetAndRotation(-23.0F, -14.3722F, 21.0468F, 0.6085F, -0.3717F, 0.0958F)
        );
        head.addOrReplaceChild(
           "cube_r94",
           CubeListBuilder.create().texOffs(668, 646).mirror().addBox(-2.9237F, -3.0F, -1.6504F, 5.0F, 5.0F, 12.0F).mirror(false),
           PartPose.offsetAndRotation(9.144F, -6.3722F, -12.9531F, -0.2618F, 0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r95",
           CubeListBuilder.create().texOffs(604, 96).mirror().addBox(-2.9237F, -3.0F, -1.6504F, 7.0F, 5.0F, 12.0F).mirror(false),
           PartPose.offsetAndRotation(9.144F, -2.3722F, -12.9531F, -0.5236F, 0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r96",
           CubeListBuilder.create().texOffs(518, 645).mirror().addBox(-0.9237F, -1.0F, -1.6504F, 5.0F, 4.0F, 10.0F).mirror(false),
           PartPose.offsetAndRotation(8.144F, -1.3722F, -14.9531F, -0.8727F, 0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r97",
           CubeListBuilder.create().texOffs(668, 646).addBox(-2.0763F, -3.0F, -1.6504F, 5.0F, 5.0F, 12.0F),
           PartPose.offsetAndRotation(-9.0F, -6.3722F, -12.9531F, -0.2618F, -0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r98",
           CubeListBuilder.create().texOffs(604, 96).addBox(-4.0763F, -3.0F, -1.6504F, 7.0F, 5.0F, 12.0F),
           PartPose.offsetAndRotation(-9.0F, -2.3722F, -12.9531F, -0.5236F, -0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r99",
           CubeListBuilder.create().texOffs(518, 645).addBox(-4.0763F, -1.0F, -1.6504F, 5.0F, 4.0F, 10.0F),
           PartPose.offsetAndRotation(-8.0F, -1.3722F, -14.9531F, -0.8727F, -0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r100",
           CubeListBuilder.create().texOffs(258, 648).mirror().addBox(-2.9237F, -5.0F, -1.6504F, 7.0F, 7.0F, 18.0F).mirror(false),
           PartPose.offsetAndRotation(19.144F, -12.3722F, 8.0469F, 0.3491F, 0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r101",
           CubeListBuilder.create().texOffs(258, 648).addBox(-4.0763F, -5.0F, -1.6504F, 7.0F, 7.0F, 18.0F),
           PartPose.offsetAndRotation(-19.0F, -12.3722F, 8.0469F, 0.3491F, -0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r102",
           CubeListBuilder.create().texOffs(684, 384).mirror().addBox(-2.9237F, -5.0F, -1.6504F, 7.0F, 7.0F, 10.0F).mirror(false),
           PartPose.offsetAndRotation(14.144F, -14.3722F, 2.0469F, -0.1745F, 0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r103",
           CubeListBuilder.create().texOffs(684, 384).addBox(-4.0763F, -5.0F, -1.6504F, 7.0F, 7.0F, 10.0F),
           PartPose.offsetAndRotation(-14.0F, -14.3722F, 2.0469F, -0.1745F, -0.5672F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r104",
           CubeListBuilder.create().texOffs(308, 648).mirror().addBox(2.0F, -2.0F, -15.0F, 9.0F, 9.0F, 16.0F).mirror(false),
           PartPose.offsetAndRotation(8.144F, -18.3722F, 1.0469F, 0.0F, 0.1309F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r105",
           CubeListBuilder.create().texOffs(308, 648).addBox(-11.0F, -2.0F, -15.0F, 9.0F, 9.0F, 16.0F),
           PartPose.offsetAndRotation(-8.0F, -18.3722F, 1.0469F, 0.0F, -0.1309F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r106",
           CubeListBuilder.create().texOffs(160, 681).addBox(-3.0F, -1.0F, -3.0F, 6.0F, 7.0F, 11.0F),
           PartPose.offsetAndRotation(0.0F, -18.3722F, 2.0469F, -0.1309F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r107",
           CubeListBuilder.create().texOffs(636, 294).addBox(-3.0F, 0.0F, -14.0F, 6.0F, 10.0F, 22.0F),
           PartPose.offsetAndRotation(0.0F, -18.3722F, -5.9531F, 0.2618F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r108",
           CubeListBuilder.create().texOffs(644, 663).addBox(-5.0F, -3.0F, -9.0F, 9.0F, 10.0F, 12.0F),
           PartPose.offsetAndRotation(0.0F, -9.3722F, -39.9531F, -1.0036F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r109",
           CubeListBuilder.create()
              .texOffs(238, 176)
              .mirror()
              .addBox(5.0F, 6.0F, -8.0F, 0.0F, 2.0F, 6.0F)
              .mirror(false)
              .texOffs(238, 176)
              .addBox(-4.144F, 6.0F, -8.0F, 0.0F, 2.0F, 6.0F),
           PartPose.offsetAndRotation(-0.856F, -7.3722F, -41.9531F, -0.2182F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r110",
           CubeListBuilder.create().texOffs(52, 669).addBox(-5.0F, -3.0F, -8.0F, 9.0F, 10.0F, 11.0F),
           PartPose.offsetAndRotation(0.0F, -8.3722F, -41.9531F, -0.2182F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r111",
           CubeListBuilder.create()
              .texOffs(238, 131)
              .addBox(-6.0F, -10.0F, -13.0F, 0.0F, 30.0F, 3.0F)
              .texOffs(238, 131)
              .mirror()
              .addBox(6.144F, -10.0F, -13.0F, 0.0F, 30.0F, 3.0F)
              .mirror(false)
              .texOffs(238, 131)
              .addBox(-6.0F, -10.0F, -13.0F, 0.0F, 30.0F, 3.0F),
           PartPose.offsetAndRotation(0.0F, -11.3722F, -33.9531F, 1.3963F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r112",
           CubeListBuilder.create()
              .texOffs(426, 620)
              .addBox(-6.0F, -10.0F, -11.0F, 12.0F, 30.0F, 12.0F)
              .texOffs(426, 620)
              .mirror()
              .addBox(-5.856F, -10.0F, -11.0F, 12.0F, 30.0F, 12.0F)
              .mirror(false),
           PartPose.offsetAndRotation(0.0F, -12.3722F, -33.9531F, 1.3963F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r113",
           CubeListBuilder.create()
              .texOffs(146, 292)
              .addBox(-5.0F, 1.0F, -4.0F, 11.0F, 3.0F, 8.0F)
              .texOffs(146, 292)
              .addBox(-5.0F, 1.0F, -4.0F, 11.0F, 3.0F, 8.0F),
           PartPose.offsetAndRotation(-3.0F, -12.3722F, -21.9531F, -0.6382F, -0.8393F, 0.4227F)
        );
        head.addOrReplaceChild(
           "cube_r114",
           CubeListBuilder.create()
              .texOffs(570, 686)
              .addBox(-4.0F, 1.0F, 2.0F, 10.0F, 7.0F, 5.0F)
              .texOffs(570, 686)
              .addBox(-4.0F, 1.0F, 2.0F, 10.0F, 7.0F, 5.0F),
           PartPose.offsetAndRotation(-5.0F, -14.3722F, -21.9531F, -0.4553F, -0.7679F, 0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r115",
           CubeListBuilder.create()
              .texOffs(622, 31)
              .addBox(-5.0F, -2.0F, -18.0F, 10.0F, 9.0F, 19.0F)
              .texOffs(622, 31)
              .mirror()
              .addBox(-4.856F, -2.0F, -18.0F, 10.0F, 9.0F, 19.0F)
              .mirror(false)
              .texOffs(622, 31)
              .addBox(-5.0F, -2.0F, -18.0F, 10.0F, 9.0F, 19.0F),
           PartPose.offsetAndRotation(0.0F, -14.3722F, -19.9531F, 0.48F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r116",
           CubeListBuilder.create()
              .texOffs(628, 196)
              .addBox(-8.0F, 0.0F, -15.0F, 16.0F, 20.0F, 13.0F)
              .texOffs(628, 196)
              .mirror()
              .addBox(-7.856F, 0.0F, -15.0F, 16.0F, 20.0F, 13.0F)
              .mirror(false)
              .texOffs(628, 196)
              .addBox(-8.0F, 0.0F, -15.0F, 16.0F, 20.0F, 13.0F),
           PartPose.offsetAndRotation(0.0F, -6.3722F, 8.0469F, -0.3491F, 0.0F, 0.0F)
        );
        head.addOrReplaceChild(
           "cube_r117",
           CubeListBuilder.create()
              .texOffs(68, 611)
              .addBox(-5.0F, 1.0F, -17.0F, 11.0F, 3.0F, 26.0F)
              .texOffs(68, 611)
              .addBox(-5.0F, 1.0F, -17.0F, 11.0F, 3.0F, 26.0F),
           PartPose.offsetAndRotation(-5.0F, -7.3722F, -19.9531F, 0.1731F, -0.2415F, 0.0459F)
        );
        head.addOrReplaceChild(
           "cube_r118",
           CubeListBuilder.create()
              .texOffs(184, 292)
              .addBox(-4.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F)
              .texOffs(184, 292)
              .addBox(-4.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F),
           PartPose.offsetAndRotation(-5.0F, -17.3722F, -19.9531F, 0.1992F, -0.7679F, 0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r119",
           CubeListBuilder.create()
              .texOffs(652, 350)
              .addBox(-5.0F, 0.0F, -6.0F, 11.0F, 4.0F, 10.0F)
              .texOffs(652, 350)
              .addBox(-5.0F, 0.0F, -6.0F, 11.0F, 4.0F, 10.0F),
           PartPose.offsetAndRotation(-5.0F, -15.3722F, -19.9531F, -0.1062F, -0.7679F, 0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r120",
           CubeListBuilder.create()
              .texOffs(214, 292)
              .addBox(-4.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F)
              .texOffs(214, 292)
              .addBox(-4.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F),
           PartPose.offsetAndRotation(-8.0F, -18.3722F, -16.9531F, 0.1992F, -0.7679F, 0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r121",
           CubeListBuilder.create()
              .texOffs(476, 616)
              .addBox(-5.0F, 1.0F, -10.0F, 19.0F, 12.0F, 17.0F)
              .texOffs(476, 616)
              .addBox(-5.0F, 1.0F, -10.0F, 19.0F, 12.0F, 17.0F),
           PartPose.offsetAndRotation(-5.0F, -10.3722F, -21.9531F, -0.4553F, -0.7679F, 0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r122",
           CubeListBuilder.create().texOffs(146, 292).mirror().addBox(-6.0F, 1.0F, -4.0F, 11.0F, 3.0F, 8.0F).mirror(false),
           PartPose.offsetAndRotation(3.144F, -12.3722F, -21.9531F, -0.6382F, 0.8393F, -0.4227F)
        );
        head.addOrReplaceChild(
           "cube_r123",
           CubeListBuilder.create().texOffs(570, 686).mirror().addBox(-6.0F, 1.0F, 2.0F, 10.0F, 7.0F, 5.0F).mirror(false),
           PartPose.offsetAndRotation(5.144F, -14.3722F, -21.9531F, -0.4553F, 0.7679F, -0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r124",
           CubeListBuilder.create().texOffs(652, 350).mirror().addBox(-6.0F, 0.0F, -6.0F, 11.0F, 4.0F, 10.0F).mirror(false),
           PartPose.offsetAndRotation(5.144F, -15.3722F, -19.9531F, -0.1062F, 0.7679F, -0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r125",
           CubeListBuilder.create().texOffs(68, 611).mirror().addBox(-6.0F, 1.0F, -17.0F, 11.0F, 3.0F, 26.0F).mirror(false),
           PartPose.offsetAndRotation(5.144F, -7.3722F, -19.9531F, 0.1731F, 0.2415F, -0.0459F)
        );
        head.addOrReplaceChild(
           "cube_r126",
           CubeListBuilder.create().texOffs(184, 292).mirror().addBox(-6.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F).mirror(false),
           PartPose.offsetAndRotation(5.144F, -17.3722F, -19.9531F, 0.1992F, 0.7679F, -0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r127",
           CubeListBuilder.create().texOffs(214, 292).mirror().addBox(-6.0F, 0.0F, -6.0F, 10.0F, 4.0F, 5.0F).mirror(false),
           PartPose.offsetAndRotation(8.144F, -18.3722F, -16.9531F, 0.1992F, 0.7679F, -0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r128",
           CubeListBuilder.create().texOffs(476, 616).mirror().addBox(-14.0F, 1.0F, -10.0F, 19.0F, 12.0F, 17.0F).mirror(false),
           PartPose.offsetAndRotation(5.144F, -10.3722F, -21.9531F, -0.4553F, 0.7679F, -0.3505F)
        );
        head.addOrReplaceChild(
           "cube_r129",
           CubeListBuilder.create().texOffs(220, 601).addBox(-11.0F, -2.0F, -14.0F, 23.0F, 14.0F, 15.0F),
           PartPose.offsetAndRotation(0.0F, -8.3722F, -5.9531F, -0.3491F, 0.0F, 0.0F)
        );
        var jaw = head.addOrReplaceChild(
           "Jaw",
           CubeListBuilder.create()
              .texOffs(68, 572)
              .addBox(-5.0F, -5.1818F, -33.2254F, 8.0F, 2.0F, 37.0F)
              .texOffs(68, 572)
              .mirror()
              .addBox(-2.856F, -5.1818F, -33.2254F, 8.0F, 2.0F, 37.0F)
              .mirror(false),
           PartPose.offsetAndRotation(0.0F, 6.6278F, -16.9531F, -0.1309F, 0.0F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r130",
           CubeListBuilder.create().texOffs(636, 326).addBox(-3.0F, -2.0F, -25.0F, 8.0F, 2.0F, 22.0F),
           PartPose.offsetAndRotation(-9.0F, -3.1818F, 2.7746F, 0.0F, -0.2618F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r131",
           CubeListBuilder.create().texOffs(640, 229).addBox(-3.0F, -4.0F, -29.0F, 5.0F, 5.0F, 24.0F),
           PartPose.offsetAndRotation(-5.0F, 0.8182F, 2.7746F, -0.0873F, -0.2618F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r132",
           CubeListBuilder.create().texOffs(52, 640).addBox(-2.0F, -4.0F, -29.0F, 5.0F, 5.0F, 24.0F),
           PartPose.offsetAndRotation(5.0F, 0.8182F, 2.7746F, -0.0873F, 0.2618F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r133",
           CubeListBuilder.create().texOffs(578, 59).addBox(-2.0F, -4.0F, -37.0F, 5.0F, 5.0F, 32.0F),
           PartPose.offsetAndRotation(9.0F, 0.8182F, 2.7746F, -0.0873F, 0.2618F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r134",
           CubeListBuilder.create().texOffs(576, 568).addBox(-3.0F, -4.0F, -37.0F, 5.0F, 5.0F, 32.0F),
           PartPose.offsetAndRotation(-9.0F, 0.8182F, 2.7746F, -0.0873F, -0.2618F, 0.0F)
        );
        jaw.addOrReplaceChild(
           "cube_r135",
           CubeListBuilder.create().texOffs(258, 630).addBox(-3.0F, -3.3802F, -2.6457F, 10.0F, 9.0F, 9.0F),
           PartPose.offsetAndRotation(4.0F, -1.1818F, -3.2254F, 0.0252F, 0.276F, -0.1325F)
        );
        jaw.addOrReplaceChild(
           "cube_r136",
           CubeListBuilder.create().texOffs(122, 681).addBox(-7.0F, -3.3802F, -2.6457F, 10.0F, 9.0F, 9.0F),
           PartPose.offsetAndRotation(-3.0F, -1.1818F, -3.2254F, 0.0252F, -0.276F, 0.1325F)
        );
        jaw.addOrReplaceChild(
           "cube_r137",
           CubeListBuilder.create()
              .texOffs(540, 686)
              .addBox(-3.0F, -2.0F, -36.0F, 8.0F, 5.0F, 7.0F)
              .texOffs(676, 282)
              .addBox(-5.0F, -2.0F, -36.0F, 8.0F, 5.0F, 7.0F),
           PartPose.offsetAndRotation(0.0F, 10.8182F, -1.2254F, -0.4363F, 0.0F, 0.0F)
        );
        return LayerDefinition.create(mesh, 1024, 1024).bakeRoot().getChild("Head");
    }

    private static ModelPart crown() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < 3; i++) {
                int size = 7 - 2 * i;
                root.addOrReplaceChild("horn" + side + "_" + i, CubeListBuilder.create().texOffs(737, 257)
                        .addBox(-size * .5f, -size * .5f, -3, size, size, 15 - i),
                        PartPose.offsetAndRotation(side * (11 + 5 * i), -17 - 5 * i, -5 + 9 * i,
                                .51f - i * .075f, side * .45f, side * .17f));
                root.addOrReplaceChild("ridge" + side + "_" + i, CubeListBuilder.create().texOffs(745, 276)
                        .addBox(-2, -3, -4, 4, 8, 11), PartPose.offsetAndRotation(
                                side * (13 + 1.7f * i), -11 + i * 3, -15 + i * 6, -.48f, side * .32f, side * .19f));
            }
        }
        return LayerDefinition.create(mesh, 1024, 512).bakeRoot();
    }

    // The world model is nearly black at GUI scale. These raised plates, eye slits and
    // staggered fangs make the silhouette readable without changing the world texture.
    private static ModelPart accents() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        for (int side : new int[]{-1, 1}) {
            root.addOrReplaceChild("eye" + side, CubeListBuilder.create().texOffs(889, 260)
                    .addBox(-1.5f, -1.45f, -4, 3, 3, 9),
                    PartPose.offsetAndRotation(side * 17, -10.5f, -22.5f, .31f, side * .25f, 0));
            root.addOrReplaceChild("brow" + side, CubeListBuilder.create().texOffs(813, 262)
                    .addBox(-1.5f, -1, -6, 3, 2, 14),
                    PartPose.offsetAndRotation(side * 15.8f, -15, -20, .38f, side * .23f, 0));
            for (int i = 0; i < 5; i++) {
                root.addOrReplaceChild("fang" + side + "_" + i, CubeListBuilder.create().texOffs(813, 257)
                        .addBox(-1, -1, -1, 2, i % 2 == 0 ? 4 : 6, 2),
                        PartPose.offsetAndRotation(side * 6.1f, -2, -46 + i * 4.3f, .15f, 0, 0));
            }
            root.addOrReplaceChild("crest" + side, CubeListBuilder.create().texOffs(820, 260)
                    .addBox(-1.5f, -1.5f, -2, 3, 3, 13),
                    PartPose.offsetAndRotation(side * 22, -28, 15, .40f, side * .45f, side * .17f));
        }
        return LayerDefinition.create(mesh, 1024, 512).bakeRoot();
    }

    static void render(PoseStack pose, MultiBufferSource.BufferSource buffers, DragonHudState s, float alpha) {
        jaw.xRot = .11f + .04f * sin(s.age * .135f) + .17f * s.attack + .18f * s.resonance
                + .14f * s.damage + .16f * s.exit;
        drawPair(pose, buffers, s, SKIN, skull, tint(mix(0xffefff, 0xff88b7, s.danger), alpha * alpha));
        drawPair(pose, buffers, s, ARMOR, crown, tint(mix(0xecacff, 0xff5098, s.danger), alpha));
        drawPair(pose, buffers, s, LUMINOUS, accents,
                tint(mix(0xf9caff, 0xff5f91, s.danger), alpha * (.68f + .32f * s.light)));
        drawPair(pose, buffers, s, EYES, skull, tint(0xffefff, alpha * (.58f + .42f * s.light)));
        VertexConsumer out = buffers.getBuffer(INK);
        eye(out, pose.last().pose(), left.x, left.y, left.z, s, alpha);
        eye(out, pose.last().pose(), right.x, right.y, right.z, s, alpha);
        buffers.endBatch(INK);
    }

    private static void drawPair(PoseStack pose, MultiBufferSource.BufferSource buffers, DragonHudState s,
                                 RenderType layer, ModelPart part, int color) {
        VertexConsumer out = buffers.getBuffer(layer);
        for (int side = -1; side <= 1; side += 2) {
            float phase = s.age * .105f + side * .83f;
            float attack = s.attack + .4f * s.resonance;
            float spread = 1 - s.entry + s.exit;
            float yaw = side * (1.91f + .077f * sin(phase) + .18f * attack + .43f * spread);
            float pitch = .032f + .052f * sin(phase * .93f) - .095f * attack;
            float roll = side * (.04f * sin(phase * 1.21f) + .1f * s.damage - .13f * spread);
            pose.pushPose();
            try {
                float x = 362 + side * (301 - 16 * spread - attack * 3);
                float y = 70 + 1.9f * sin(phase) - attack * 2 - 5 * s.exit;
                float z = 93 - 15 * spread;
                pose.translate(x, y, z);
                rotation.rotationZYX(roll, yaw, pitch);
                if (layer == EYES) {
                    // Project the visible eye socket once for a camera-facing glow.
                    Vector3f socket = side < 0 ? left : right;
                    rotation.transform(socket.set(-side * 17, -10.5f, -22.5f));
                    socket.mul(22f / 16).add(x, y, z + 9);
                }
                pose.mulPose(rotation);
                pose.scale(22, 22, 22);
                part.render(pose, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
            } finally {
                pose.popPose();
            }
        }
        buffers.endBatch(layer);
    }
}
