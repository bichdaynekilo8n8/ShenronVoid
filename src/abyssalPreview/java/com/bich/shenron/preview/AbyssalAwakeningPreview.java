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
public final class AbyssalAwakeningPreview {
    private static final String[] ANGLES={"front","side","upper","baseline"};
    private static ShenronBossEntity boss;
    private static volatile int take,id=-1;
    private static volatile long start=Long.MAX_VALUE;
    private static long ready=Long.MIN_VALUE,lastFrame=Long.MIN_VALUE;
    private static int image,oldTake=-1;
    private static long renderStart;
    private static final java.util.Map<String,java.util.List<Double>> samples=new java.util.LinkedHashMap<>();
    private static boolean reportWritten;
    private static final java.util.Map<String,java.util.List<Integer>> fpsSamples=new java.util.LinkedHashMap<>();
    private static final java.util.Set<String> fpsTicks=new java.util.HashSet<>();
    @SubscribeEvent public static void before(RenderFrameEvent.Pre event){
        if(take==3){try{
            var field=com.bich.shenron.client.renderer.layer.AbyssalAwakeningVfx.class.getDeclaredField("DETAILS");
            field.setAccessible(true);((java.util.Map<?,?>)field.get(null)).clear();
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}}
        renderStart=System.nanoTime();
    }
    private static void report(){
        var result=new StringBuilder("CPU render-event elapsed ms; includes body/world/UI submission, excludes PNG write. Not GPU frame time or a certified p95 benchmark.\n");
        for(var entry:samples.entrySet()){
            var values=entry.getValue();values.sort(Double::compare);
            result.append(entry.getKey()).append(" frames=").append(values.size());
            if(!values.isEmpty())result.append(" p50_ms=").append(values.get(values.size()/2)).append(" p95_ms=").append(values.get((int)((values.size()-1)*.95)));
            var fps=fpsSamples.getOrDefault(entry.getKey(),java.util.List.of());
            result.append(" fps_samples=").append(fps);
            result.append('\n');
        }
        try{java.nio.file.Files.writeString(java.nio.file.Path.of("../../build/phase3-awakening/render-samples.txt"),result);}catch(Exception e){throw new IllegalStateException(e);}
    }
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
            if(take==0)player.connection.teleport(0,122.5,16,180,0);
            else if(take==1)player.connection.teleport(12,122.5,4,90,0);
            else if(take==2)player.connection.teleport(0,131,16,180,35);
            else player.connection.teleport(0,122.5,16,180,0);
            boss=ModEntities.SHENRON.get().create(level);boss.moveTo(0,120,4,0,0);boss.setNoAi(true);
            boss.configurePhaseForCommand(2,null);level.addFreshEntity(boss);id=boss.getId();start=now+30;
        }
        if(now==start){boss.setNoAi(false);boss.enterPhaseThreeInsteadOfDying(boss.damageSources().mobAttack(boss));}
        if(now-start>=420){boss.discard();boss=null;id=-1;take++;ready=now+20;}
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        var mc=Minecraft.getInstance();mc.options.pauseOnLostFocus=false;
        if(take<4&&mc.level!=null&&mc.screen==null&&!mc.isPaused()){
            long age=mc.level.getGameTime()-start;
            if(age>=40&&age<400&&age%40==0&&fpsTicks.add(take+":"+age))fpsSamples.computeIfAbsent(ANGLES[take],k->new java.util.ArrayList<>()).add(mc.getFps());
            if(age>=40&&age<400)samples.computeIfAbsent(ANGLES[take],k->new java.util.ArrayList<>()).add((System.nanoTime()-renderStart)/1e6);
        }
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
        if(take>=4){if(!reportWritten){reportWritten=true;report();}mc.stop();return;}
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.isPaused())return;
        long now=mc.level.getGameTime(),age=now-start;
        if(age<0||age>414||now==lastFrame||(age&1)!=0||mc.level.getEntity(id)==null)return;
        if(oldTake!=take){oldTake=take;image=0;}lastFrame=now;
        capture(mc,ANGLES[take]+"-"+String.format("%04d",image++)+".png");
    }
    private static void capture(Minecraft mc,String name){
        try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            Path folder=Path.of("../../build/phase3-awakening/frames").toAbsolutePath().normalize();Files.createDirectories(folder);
            capture.writeToFile(folder.resolve(name));
        }catch(Exception e){throw new IllegalStateException("preview capture",e);}
    }
}
