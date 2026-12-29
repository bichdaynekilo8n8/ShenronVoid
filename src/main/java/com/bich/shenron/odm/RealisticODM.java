package com.bich.shenron.odm;


public final class RealisticODM {
   private static boolean enabled = true;
   public static final double DRAG_COEFF = 0.02;
   public static final double ROPE_DRAG_COEFF = 0.005;
   public static final double ROPE_SWING_DAMPING = 0.99;
   public static final float HANG_BODY_FOLLOW = 0.25F;
   public static final double ORBIT_UP_STRENGTH = 1.0;
   public static final double ORBIT_UP_RAMP = 0.2;
   public static final double ROPE_MIN_LENGTH = 1.5;
   public static final double ROPE_STIFFNESS = 0.5;
   public static final float TILT_ROPE_FOLLOW = 0.3F;
   public static final float TILT_FRACTION = 0.75F;
   public static final float TILT_MAX_DEGREES = 70.0F;
   public static final float TILT_SIDE_FRACTION = 0.45F;
   public static final float TILT_SIDE_MAX_DEGREES = 35.0F;
   public static final float TILT_EASE = 0.15F;

   public static boolean isEnabled() {
      return enabled;
   }

   public static void setEnabled(boolean value) {
      enabled = value;
   }

   private RealisticODM() {
   }
}
