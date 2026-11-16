package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AbyssalAwakeningRulesTest {
    @Test void actualGeckoParserBakes400TicksWithoutNegativeFrames() throws Exception {
        var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/assets/shenronvoid/animations/entity/shenron_phase1.animation.json"))).getAsJsonObject();
        var input=new com.google.gson.JsonObject();
        input.add("animation.shenron.phase3_awaken",json.getAsJsonObject("animations").get("animation.shenron.phase3_awaken"));
        var baked=software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter.GEO_GSON.fromJson(input,
                software.bernie.geckolib.loading.object.BakedAnimations.class);
        var animation=baked.getAnimation("animation.shenron.phase3_awaken");
        assertEquals(400,animation.length());assertEquals(32,animation.boneAnimations().length);
        for(var bone:animation.boneAnimations())for(var stack:java.util.List.of(bone.positionKeyFrames(),bone.rotationKeyFrames(),bone.scaleKeyFrames()))
            for(var axis:java.util.List.of(stack.xKeyframes(),stack.yKeyframes(),stack.zKeyframes()))
                for(var key:axis){assertTrue(key.length()>=0,bone.boneName());assertTrue(Double.isFinite(key.endValue().get()));}
    }
    @Test void hushReleaseAndCleanupRespectBoundaries(){
        for(double t=344;t<=360;t+=.25){
            assertEquals(.05,AbyssalAwakeningRules.music(t),1e-6);
            assertEquals(.14,AbyssalAwakeningRules.glow(t,.45F,false),1e-6);
            for(int i=0;i<3;i++)assertTrue(AbyssalAwakeningRules.ringGain(t,i)*.48<=.08);
            if(t<360)for(int onset:AbyssalAwakeningRules.BOLTS)assertFalse(t>=onset&&t<onset+4);
        }
        assertEquals(0,AbyssalAwakeningRules.glowWeight(400));
        assertEquals(.45,AbyssalAwakeningRules.glow(400,.45F,false),1e-6);
        for(int onset:AbyssalAwakeningRules.PULSES)assertFalse(AbyssalAwakeningRules.pulseAlive(400,onset));
        for(int i=0;i<3;i++)assertEquals(0,AbyssalAwakeningRules.ringGain(400,i));
        assertEquals(0,AbyssalAwakeningRules.coreAlpha(400));
        assertEquals(0,AbyssalAwakeningRules.e(344,200,216,324,344));
        assertEquals(.15,AbyssalAwakeningRules.spinTime(350)-AbyssalAwakeningRules.spinTime(349),1e-6);
    }
    @Test void distanceHysteresisAndSceneBudgetAreBounded(){
        assertEquals(2,AbyssalAwakeningRules.distanceTier(33,2));
        assertEquals(1,AbyssalAwakeningRules.distanceTier(35,2));
        assertEquals(1,AbyssalAwakeningRules.distanceTier(31,1));
        assertEquals(2,AbyssalAwakeningRules.distanceTier(29,1));
        assertEquals(1,AbyssalAwakeningRules.distanceTier(65,1));
        assertEquals(0,AbyssalAwakeningRules.distanceTier(67,1));
        assertEquals(-1,AbyssalAwakeningRules.distanceTier(99,0));
        assertEquals(-1,AbyssalAwakeningRules.distanceTier(Double.NaN,0));
        assertTrue(2*AbyssalAwakeningRules.triangleCap(2)+AbyssalAwakeningRules.triangleCap(0)<=8192);
        assertTrue(3*2*16*4+16*4+12<=AbyssalAwakeningRules.triangleCap(0));
    }
}
