package com.bich.shenron.combat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LindverInvocationRulesTest {
    @Test void twoActualClipsParseInGecko484() throws Exception {
        for(var pair:java.util.List.of(new String[]{"shenron_phase1","animation.shenron.phase4_summon","140","32"},
                new String[]{"lindver","animation.lindver.phase4_materialize","40","198"})){
            var json=com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(java.nio.file.Path.of(
                    "src/main/resources/assets/shenronvoid/animations/entity/"+pair[0]+".animation.json"))).getAsJsonObject();
            var input=new com.google.gson.JsonObject();input.add(pair[1],json.getAsJsonObject("animations").get(pair[1]));
            var baked=software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter.GEO_GSON.fromJson(input,
                    software.bernie.geckolib.loading.object.BakedAnimations.class).getAnimation(pair[1]);
            assertEquals(Integer.parseInt(pair[2]),baked.length());assertEquals(Integer.parseInt(pair[3]),baked.boneAnimations().length);
            for(var bone:baked.boneAnimations())for(var stack:java.util.List.of(bone.rotationKeyFrames(),bone.positionKeyFrames(),bone.scaleKeyFrames()))
                for(var axis:java.util.List.of(stack.xKeyframes(),stack.yKeyframes(),stack.zKeyframes()))for(var frame:axis){
                    assertTrue(frame.length()>=0,bone.boneName());assertTrue(Double.isFinite(frame.endValue().get()));
                }
        }
    }
    @Test void crossFadeUses120To140AndActualZeroAtBirth(){
        double[] ticks={100,110,120,130,136,140},owner={1,1,1,.5,.104,0},body={0,.15625,.5,.84375,.972,1};
        for(int i=0;i<ticks.length;i++){
            assertEquals(owner[i],LindverInvocationRules.ownerAlpha(ticks[i]),1e-6);
            assertEquals(body[i],LindverInvocationRules.bodyAlpha(ticks[i]-100),1e-6);
            assertEquals(.72+.28*body[i],LindverInvocationRules.bodyScale(ticks[i]-100),1e-6);
        }
        assertEquals(.7,LindverInvocationRules.aperture(100,false),1e-6);
        assertEquals(0,LindverInvocationRules.aperture(140,true));
    }
}
