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
public final class SilverAwakeningPreview {
    private static final String[] ANGLES={"front","side","upper"};
    private static ShenronBossEntity boss;
    private static volatile int take,id=-1;
    private static volatile long start=Long.MAX_VALUE;
    private static long ready=Long.MIN_VALUE,lastFrame=Long.MIN_VALUE;
    private static int image,oldTake=-1;
    private static final java.util.Set<String> screens=new java.util.HashSet<>();
    @SubscribeEvent public static void server(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level)||level.dimension()!=net.minecraft.world.level.Level.OVERWORLD
                ||level.getServer().getPlayerList().getPlayers().isEmpty()||take>=3)return;
        var player=level.getServer().getPlayerList().getPlayers().getFirst();
        long now=level.getGameTime();
        if(ready==Long.MIN_VALUE){ready=now+40;player.setGameMode(GameType.SPECTATOR);
            for(int x=-20;x<=20;x++)for(int z=-20;z<=20;z++)level.setBlock(new BlockPos(x,119,z),Blocks.SEA_LANTERN.defaultBlockState(),2);
            level.setDayTime(6000);level.setWeatherParameters(0,0,false,false);}
        if(now<ready)return;
        if(boss==null){
            player.setGameMode(GameType.SPECTATOR);
            if(take==0)player.connection.teleport(0,120,10,180,0);
            else if(take==1)player.connection.teleport(6,120,4,90,0);
            else player.connection.teleport(0,125,10,180,38);
            boss=ModEntities.SHENRON.get().create(level);boss.moveTo(0,120,4,0,0);boss.setNoAi(true);
            level.addFreshEntity(boss);id=boss.getId();start=now+30;
        }
        if(now==start){boss.setNoAi(false);boss.awakenInsteadOfDying(boss.damageSources().mobAttack(boss));}
        if(now-start>=214){boss.discard();boss=null;id=-1;take++;ready=now+20;}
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
        if(take>=3){mc.stop();return;}
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.isPaused())return;
        long now=mc.level.getGameTime(),age=now-start;
        if(age<0||age>208||now==lastFrame||(age&1)!=0||mc.level.getEntity(id)==null)return;
        if(oldTake!=take){oldTake=take;image=0;}lastFrame=now;
        capture(mc,ANGLES[take]+"-"+String.format("%04d",image++)+".png");
    }
    private static void capture(Minecraft mc,String name){
        try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            Path folder=Path.of("../../build/phase2-awakening/frames").toAbsolutePath().normalize();Files.createDirectories(folder);
            capture.writeToFile(folder.resolve(name));
        }catch(Exception e){throw new IllegalStateException("preview capture",e);}
    }
}
