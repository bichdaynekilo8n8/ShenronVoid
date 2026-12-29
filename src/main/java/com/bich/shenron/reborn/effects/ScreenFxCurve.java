package com.bich.shenron.reborn.effects;

import java.util.Locale;

public final class ScreenFxCurve {
   public static final byte ROAR = 0;
   public static final byte BEAM = 1;
   public static final byte BLAST = 2;
   public static final byte DRAGON = 3;
   public static final float ROAR_PEAK = 0.03F;
   public static final float BEAM_PEAK = 0.012F;
   public static final float BLAST_PEAK = 0.04F;
   public static final float BLAST_ECHO = 0.016F;
   public static final float BLAST_GLITCH = 0.15F;
   public static final float BLAST_ECHO_GLITCH = 0.05F;
   public static final float DRAGON_PEAK = 0.02F;
   public static final double GLITCH_RANGE = 20.0;
   public static final long GLITCH_COOLDOWN_MS = 3500L;

   private ScreenFxCurve() {
   }

   public static long duration(byte kind) {
      return switch (kind) {
         case 0 -> 1600L;
         case 1 -> 600L;
         default -> 1100L;
         case 3 -> 700L;
      };
   }

   public static float strength(byte kind, long ms) {
      if (ms >= 0L && ms < duration(kind)) {
         float t = (float)ms;
         switch (kind) {
            case 0:
               if (t < 150.0F) {
                  return 0.03F * smooth(t / 150.0F);
               } else {
                  if (t < 600.0F) {
                     return 0.03F;
                  }

                  float f = 1.0F - (t - 600.0F) / 1000.0F;
                  return 0.03F * f * f;
               }
            case 1:
               if (t < 60.0F) {
                  return 0.012F * (t / 60.0F);
               }

               float f = 1.0F - (t - 60.0F) / 540.0F;
               return 0.012F * f * f;
            case 2:
            default:
               if (t < 300.0F) {
                  return lerp(t / 300.0F, 0.04F, 0.016F);
               }

               float decay = 1.0F - (t - 300.0F) / 800.0F;
               return 0.016F * decay * decay;
            case 3:
               if (t < 80.0F) {
                  return 0.02F * smooth(t / 80.0F);
               } else {
                  float ramp = 1.0F - (t - 80.0F) / 620.0F;
                  return 0.02F * ramp * ramp;
               }
         }
      } else {
         return 0.0F;
      }
   }

   public static float glitch(byte kind, long ms) {
      if (kind != 2 || ms < 0L) {
         return 0.0F;
      } else if (ms < 300L) {
         return lerp((float)ms / 300.0F, 0.15F, 0.05F);
      } else {
         return ms < 500L ? 0.05F * (1.0F - (float)(ms - 300L) / 200.0F) : 0.0F;
      }
   }

   public static float shake(byte kind) {
      return switch (kind) {
         case 0 -> 0.45F;
         case 1 -> 0.2F;
         default -> 0.9F;
         case 3 -> 0.25F;
      };
   }

   public static int shakeTicks(byte kind) {
      return switch (kind) {
         case 0 -> 24;
         case 1 -> 8;
         default -> 16;
         case 3 -> 10;
      };
   }

   public static float distanceScale(byte kind, double dist) {
      boolean dragon = kind == 0 || kind == 3;
      double full = dragon ? 64.0 : 16.0;
      double none = dragon ? 192.0 : 64.0;
      if (dist <= full) {
         return 1.0F;
      } else {
         return dist >= none ? 0.0F : (float)(1.0 - (dist - full) / (none - full));
      }
   }

   private static float smooth(float x) {
      return x * x * (3.0F - 2.0F * x);
   }

   private static float lerp(float t, float a, float b) {
      return a + (b - a) * t;
   }

   public static String selfTest() {
      return String.format(
         Locale.ROOT,
         "screen fx: roar peak=%.3f, dragon hurt peak=%.3f, beam peak=%.3f glitch=%.2f, blast 0/0.3 s=%.3f/%.3f glitch %.2f/%.2f, ends=%b, roar at 128/200 blocks=%.2f/%.2f",
         strength((byte)0, 400L),
         strength((byte)3, 80L),
         strength((byte)1, 60L),
         glitch((byte)1, 60L),
         strength((byte)2, 0L),
         strength((byte)2, 300L),
         glitch((byte)2, 0L),
         glitch((byte)2, 300L),
         strength((byte)0, 1600L) == 0.0F
            && strength((byte)1, 600L) == 0.0F
            && strength((byte)2, 1100L) == 0.0F
            && strength((byte)3, 700L) == 0.0F
            && glitch((byte)2, 500L) == 0.0F,
         distanceScale((byte)0, 128.0),
         distanceScale((byte)0, 200.0)
      );
   }
}
