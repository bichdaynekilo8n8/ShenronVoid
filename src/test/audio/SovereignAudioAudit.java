import java.nio.*;
import java.nio.file.*;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Standalone audit using the same installed STB Vorbis decoder; no asset editing. */
public class SovereignAudioAudit {
    public static void main(String[] args)throws Exception {
        StringBuilder report=new StringBuilder("Decoded existing OGGs; RMS measured in 10ms windows. Device/network latency excluded.\n");
        for(String name:new String[]{"fracture","rebirth","heartbeat","armor_lock","charge","release"}){
            Path file=Path.of("src/main/resources/assets/shenronvoid/sounds/ritual/sovereign_"+name+".ogg");
            try(var stack=MemoryStack.stackPush()){
                IntBuffer channels=stack.mallocInt(1),rate=stack.mallocInt(1);
                ShortBuffer pcm=STBVorbis.stb_vorbis_decode_filename(file.toString(),channels,rate);
                if(pcm==null)throw new AssertionError("Cannot decode "+file);
                try {
                    int sampleRate=rate.get(0),stride=channels.get(0),frames=pcm.remaining()/stride,window=Math.max(1,sampleRate/100);
                    double[] rms=new double[(frames+window-1)/window];double max=0;int peak=0;
                    for(int w=0;w<rms.length;w++){
                        double sum=0;int count=0;
                        for(int f=w*window;f<Math.min(frames,(w+1)*window);f++)for(int c=0;c<stride;c++){
                            double s=pcm.get(f*stride+c)/32768D;sum+=s*s;count++;
                        }
                        rms[w]=Math.sqrt(sum/count);if(rms[w]>max){max=rms[w];peak=w;}
                    }
                    if(max<=0)throw new AssertionError("Silent "+file);
                    int onset=0;while(rms[onset]<max*.01)onset++;
                    report.append(String.format(java.util.Locale.ROOT,"%s: %dHz %dch %.3fs onset=%dms peak-RMS=%d..%dms\n",name,sampleRate,stride,frames/(double)sampleRate,onset*10,peak*10,peak*10+10));
                    if(name.equals("heartbeat")&&peak*10+10>100)throw new AssertionError("Heartbeat accent exceeds two ticks");
                }finally{MemoryUtil.memFree(pcm);}
            }
        }
        Files.createDirectories(Path.of("build/phase5-rebirth"));Files.writeString(Path.of("build/phase5-rebirth/audio-audit.txt"),report);
        System.out.print(report);
    }
}
