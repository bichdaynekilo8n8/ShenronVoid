package com.bich.shenron.preview;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.nio.file.*;

/** Opt-in video fixture only. Never included in release sources or installed in the user's world. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class LindverInvocationPreview {
    private static final String[] ANGLES={"front","side","upper","height"};
    private static ShenronBossEntity boss;
    private static volatile int take=Integer.getInteger("shenron.preview.startTake",0),id=-1;
    private static volatile long start=Long.MAX_VALUE;
    private static long ready=Long.MIN_VALUE,lastFrame=Long.MIN_VALUE;
    private static int image,oldTake=-1;
    private static final java.util.Map<String,java.util.List<Integer>> fps=new java.util.LinkedHashMap<>();
    private static final java.util.Set<String> sampled=new java.util.HashSet<>();
    private static boolean wrote;
    private static void report(){try{Files.writeString(Path.of("../../build/phase4-invocation/client-checks.txt"),"FPS during PNG capture (not a benchmark): "+fps+"\nNo retained invocation encounter after t144 in captured takes: "+fps.keySet()+".\n");}catch(Exception e){throw new IllegalStateException(e);}}
    private static final java.util.Set<String> screens=new java.util.HashSet<>();
    @SubscribeEvent public static void server(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level)||level.dimension()!=net.minecraft.world.level.Level.OVERWORLD
                ||level.getServer().getPlayerList().getPlayers().isEmpty()||take>=4)return;
        var player=level.getServer().getPlayerList().getPlayers().getFirst();
        long now=level.getGameTime();
        if(ready==Long.MIN_VALUE){ready=now+40;player.setGameMode(GameType.SPECTATOR);
            for(int x=-20;x<=20;x++)for(int z=-20;z<=20;z++)level.setBlock(new BlockPos(x,119,z),Blocks.SEA_LANTERN.defaultBlockState(),2);
            level.setDayTime(6000);level.setWeatherParameters(0,0,false,false);}
        if(now<ready)return;
        if(boss==null){
            player.setGameMode(GameType.SPECTATOR);
            if(take==0)player.connection.teleport(-3,122,19,180,0);
            else if(take==1)player.connection.teleport(10,122,7,90,0);
            else if(take==2)player.connection.teleport(8,128,16,135,25);
            else player.connection.teleport(64,139,7,90,0);
            boss=ModEntities.SHENRON.get().create(level);boss.moveTo(-3,take==3?154:120,4,0,0);boss.setNoAi(true);
            boss.configurePhaseForCommand(3,null);level.addFreshEntity(boss);id=boss.getId();start=now+30;
        }
        if(now==start){boss.setNoAi(false);boss.enterPhaseFourInsteadOfDying(boss.damageSources().mobAttack(boss));}
        if(now-start>=154){boss.discard();boss=null;id=-1;take++;ready=now+20;}
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        var mc=Minecraft.getInstance();mc.options.pauseOnLostFocus=false;
        if(mc.screen!=null){
            String screen=mc.screen.getClass().getSimpleName();
            if(screens.add(screen))capture(mc,"ui-"+screen+".png");
            // Only local preview onboarding/experimental-world confirmations, never external actions.
            if(screen.contains("Accessibility")||screen.contains("Confirm")||screen.contains("Backup"))
                for(var child:mc.screen.children())if(child instanceof net.minecraft.client.gui.components.Button button
                        && java.util.List.of("Continue","Proceed","I know what I'm doing!").contains(button.getMessage().getString())){
                    mc.execute(button::onPress);break;
                }
        }
        if(take>=4){if(!wrote){wrote=true;report();}mc.stop();return;}
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.isPaused())return;
        long now=mc.level.getGameTime(),age=now-start;
        if(age>=20&&age<140&&age%20==0&&sampled.add(take+":"+age))fps.computeIfAbsent(ANGLES[take],key->new java.util.ArrayList<>()).add(mc.getFps());
        if(age>=144){try{
            var field=com.bich.shenron.client.renderer.LindverInvocationRenderer.class.getDeclaredField("ENCOUNTERS");field.setAccessible(true);
            var local=mc.level.getEntity(id);
            if(local!=null&&((java.util.Map<?,?>)field.get(null)).containsKey(local.getUUID()))throw new IllegalStateException("invocation state survived handoff");
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
        if(age<0||age>148||now==lastFrame||(age&1)!=0||mc.level.getEntity(id)==null)return;
        if(oldTake!=take){oldTake=take;image=0;}lastFrame=now;
        capture(mc,ANGLES[take]+"-"+String.format("%04d",image++)+".png");
    }
    private static void capture(Minecraft mc,String name){
        try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            Path folder=Path.of("../../build/phase4-invocation/frames").toAbsolutePath().normalize();Files.createDirectories(folder);
            capture.writeToFile(folder.resolve(name));
        }catch(Exception e){throw new IllegalStateException("preview capture",e);}
    }
}
