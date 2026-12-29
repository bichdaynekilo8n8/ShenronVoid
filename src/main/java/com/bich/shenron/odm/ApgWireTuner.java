package com.bich.shenron.odm;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;

@net.neoforged.fml.common.EventBusSubscriber(modid = "shenronvoid", value = net.neoforged.api.distmarker.Dist.CLIENT)
public final class ApgWireTuner {
   public static final int X = 0;
   public static final int Y = 1;
   public static final int Z = 2;
   private static final float[] DEFAULTS = new float[]{0.0F, 5.7F, -11.9F};
   private static final String[] KEYS = new String[]{"x", "y", "z"};
   private static final Path FILE = net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("shenronvoid-apg-wire.properties");
   public static final float[] values = (float[])DEFAULTS.clone();
   public static boolean previewing;
   private static boolean loaded;

   private ApgWireTuner() {
   }

   @net.neoforged.bus.api.SubscribeEvent
   public static void registerCommand(net.neoforged.neoforge.client.event.RegisterClientCommandsEvent event) {
      event.getDispatcher().register(net.minecraft.commands.Commands.literal("wiretuner").executes(context -> {
         Minecraft mc = Minecraft.getInstance();
         mc.execute(() -> mc.setScreen(new ApgWireTunerScreen()));
         return 1;
      }));
   }

   public static float get(int index) {
      load();
      return values[index];
   }

   public static void reset() {
      System.arraycopy(DEFAULTS, 0, values, 0, values.length);
   }

   public static String describe() {
      float[] v = values;
      return String.format(Locale.ROOT, "APG wire origin: %.2f %.2f %.2f", v[0], v[1], v[2]);
   }

   public static void load() {
      if (!loaded) {
         loaded = true;
         if (Files.exists(FILE)) {
            Properties p = new Properties();

            try (Reader r = Files.newBufferedReader(FILE)) {
               p.load(r);
            } catch (IOException e) {
               return;
            }

            for (int i = 0; i < KEYS.length; i++) {
               String raw = p.getProperty(KEYS[i]);
               if (raw != null) {
                  try {
                     values[i] = Float.parseFloat(raw);
                  } catch (NumberFormatException var5) {
                  }
               }
            }
         }
      }
   }

   public static void save() {
      Properties p = new Properties();

      for (int i = 0; i < KEYS.length; i++) {
         p.setProperty(KEYS[i], Float.toString(values[i]));
      }

      try (Writer w = Files.newBufferedWriter(FILE)) {
         p.store(w, "Where the APG gear's wire leaves the gun, set with /wiretuner");
      } catch (IOException var6) {
      }
   }
}
