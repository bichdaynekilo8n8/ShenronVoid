package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SilverAwakeningRulesTest {
    @Test void actualGecko484ParserHasNoNegativeKeyframeDurations() throws Exception {
        var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/assets/shenronvoid/animations/entity/shenron_phase1.animation.json"))).getAsJsonObject();
        var input=new com.google.gson.JsonObject();
        input.add("animation.shenron.awaken",json.getAsJsonObject("animations").get("animation.shenron.awaken"));
        var baked=software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter.GEO_GSON.fromJson(input,
                software.bernie.geckolib.loading.object.BakedAnimations.class);
        var animation=baked.getAnimation("animation.shenron.awaken");assertNotNull(animation);
        assertEquals(200,animation.length());assertEquals(32,animation.boneAnimations().length);
        for(var bone:animation.boneAnimations())for(var stack:java.util.List.of(bone.positionKeyFrames(),bone.rotationKeyFrames(),bone.scaleKeyFrames()))
            for(var axis:java.util.List.of(stack.xKeyframes(),stack.yKeyframes(),stack.zKeyframes()))
                for(var key:axis){assertTrue(key.length()>=0,bone.boneName());assertTrue(Double.isFinite(key.endValue().get()));}
    }
    @Test void sourceTimeMatchesSpecAndRoarHold(){
        double[] t={0,40,80,120,160,164,172,188,200},s={0,68,88,119,144,154,154,167,200};
        for(int i=0;i<t.length;i++)assertEquals(s[i],SilverAwakeningRules.sourceTick(t[i]),1e-8);
        double previous=-1;
        for(double tick=0;tick<=200;tick+=.1){double sampled=SilverAwakeningRules.sourceTick(tick);
            assertTrue(sampled>=previous-1e-8);assertTrue(sampled>=0&&sampled<=200);previous=sampled;}
        for(double tick=164;tick<172;tick+=.1)assertEquals(154,SilverAwakeningRules.sourceTick(tick),1e-8);
    }
    @Test void boundedCurvesReleaseWithoutLeavingVisuals(){
        assertEquals(.55,SilverAwakeningRules.crack(40),1e-6);
        assertEquals(.8,SilverAwakeningRules.crack(80),1e-6);
        for(int tick=144;tick<=400;tick++)assertEquals(0,SilverAwakeningRules.crack(tick));
        assertEquals(.72,SilverAwakeningRules.glow(164,.3F),1e-6);
        assertEquals(.3,SilverAwakeningRules.glow(200,.3F),1e-6);
        assertEquals(.27,SilverAwakeningRules.pulse(200,.27F),1e-6);
        assertEquals(0,SilverAwakeningRules.envelope(200,32,48,186,198));
        assertEquals(0,SilverAwakeningRules.envelope(188,40,48,176,188));
        assertEquals(0,SilverAwakeningRules.tailAlpha(8));
        assertEquals(10,SilverAwakeningRules.tailRadius(8),1e-8);
        for(double tick=0;tick<220;tick+=.25){assertTrue(SilverAwakeningRules.flash(tick)<=.080001);
            assertTrue(SilverAwakeningRules.ringRadius(tick)>=1.15);}
    }
    @Test void qualityNeverUpgradesMinimalOrFarAway(){
        for(int d:new int[]{0,31*31,50*50,80*80})assertEquals(0,SilverAwakeningRules.quality(0,d));
        assertEquals(2,SilverAwakeningRules.quality(2,32*32));
        assertEquals(1,SilverAwakeningRules.quality(2,50*50));
        assertEquals(0,SilverAwakeningRules.quality(2,80*80));
        assertEquals(-1,SilverAwakeningRules.quality(2,97*97));
    }
}
