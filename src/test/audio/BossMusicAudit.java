import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.Locale;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** Run with the LWJGL/STB jars and natives from build/moddev/clientLegacyClasspath.txt. */
public final class BossMusicAudit {
    public static void main(String[] args) {
        String[] files = args.length > 0 ? args : new String[] {
                "src/main/resources/assets/shenronvoid/sounds/music/shenron_boss_music.ogg",
                "src/main/resources/assets/shenronvoid/sounds/music/lindver_phase4_music.ogg",
                "src/main/resources/assets/shenronvoid/sounds/music/shenron_phase5_music.ogg"
        };
        for (String file : files) audit(Path.of(file));
    }

    private static void audit(Path file) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channels = stack.mallocInt(1);
            IntBuffer rate = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_filename(file.toString(), channels, rate);
            if (pcm == null) throw new AssertionError("Cannot decode Vorbis music: " + file);
            try {
                int channelCount = channels.get(0);
                int sampleRate = rate.get(0);
                if ((channelCount != 1 && channelCount != 2) || sampleRate <= 0)
                    throw new AssertionError("Unsupported music format: " + file);
                // Allow a short intro, but require an audible window within three seconds. Checking
                // Ogg headers alone missed a replacement with 185 seconds of silence.
                int window = Math.max(1, sampleRate / 100) * channelCount;
                int firstAudible = -1;
                for (int start = 0; start < pcm.remaining(); start += window) {
                    int end = Math.min(pcm.remaining(), start + window);
                    double energy = 0;
                    for (int i = start; i < end; i++) {
                        double sample = pcm.get(i) / 32768.0;
                        energy += sample * sample;
                    }
                    if (Math.sqrt(energy / (end - start)) >= .001) {
                        firstAudible = start;
                        break;
                    }
                }
                double onset = firstAudible / (double) (sampleRate * channelCount);
                if (firstAudible < 0 || onset > 3.0)
                    throw new AssertionError("Music is silent or starts too late (" + onset + "s): " + file);
                System.out.printf(Locale.ROOT, "%s: PASS (%dHz, %dch, %.2fs, audible at %.2fs)%n",
                        file.getFileName(), sampleRate, channelCount,
                        pcm.remaining() / (double) (sampleRate * channelCount), onset);
            } finally {
                MemoryUtil.memFree(pcm);
            }
        }
    }
}
