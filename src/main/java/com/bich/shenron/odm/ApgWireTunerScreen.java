package com.bich.shenron.odm;

import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;

public class ApgWireTunerScreen extends Screen {
   private static final int WIDTH = 150;
   private static final int HEIGHT = 18;

   public ApgWireTunerScreen() {
      super(Component.literal("APG Wire Tuner"));
   }

   protected void init() {
      ApgWireTuner.load();
      ApgWireTuner.previewing = true;
      int left = 6;
      int top = 20;
      int row = 20;
      int i = 0;
      this.addRenderableWidget(new ApgWireTunerScreen.Slider(left, top + row * i++, "X (px)", -8.0, 8.0, 0.05, 0));
      this.addRenderableWidget(new ApgWireTunerScreen.Slider(left, top + row * i++, "Y (px)", -8.0, 16.0, 0.05, 1));
      this.addRenderableWidget(new ApgWireTunerScreen.Slider(left, top + row * i++, "Z (px)", -20.0, 8.0, 0.05, 2));
      int half = 74;
      int buttons = top + row * i + 4;
      this.addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
         ApgWireTuner.reset();
         this.rebuildWidgets();
      }).bounds(left, buttons, half, 18).build());
      this.addRenderableWidget(Button.builder(Component.literal("Copy values"), b -> {
         String line = ApgWireTuner.describe();
         this.minecraft.keyboardHandler.setClipboard(line);
         if (this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(Component.literal("Copied: " + line), false);
         }
      }).bounds(left + half + 2, buttons, half, 18).build());
      this.addRenderableWidget(
         Button.builder(
               Component.literal("Toggle view (F5)"),
               b -> this.minecraft.options.setCameraType(this.minecraft.options.getCameraType().cycle())
            )
            .bounds(left, buttons + row, 150, 18)
            .build()
      );
      this.addRenderableWidget(
         Button.builder(Component.literal("Done"), b -> this.onClose()).bounds(left, buttons + row * 2, 150, 18).build()
      );
   }

   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      super.render(graphics, mouseX, mouseY, partialTick);
      graphics.drawString(this.font, this.title.getString(), 6, 6, 16777215);
   }

   public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void removed() {
      ApgWireTuner.previewing = false;
      ApgWireTuner.save();
   }

   private static final class Slider extends AbstractSliderButton {
      private final String label;
      private final double min;
      private final double max;
      private final double step;
      private final int index;

      Slider(int x, int y, String label, double min, double max, double step, int index) {
         super(x, y, 150, 18, Component.empty(), (ApgWireTuner.values[index] - min) / (max - min));
         this.label = label;
         this.min = min;
         this.max = max;
         this.step = step;
         this.index = index;
         this.updateMessage();
      }

      private float current() {
         double raw = this.min + Mth.clamp(this.value, 0.0, 1.0) * (this.max - this.min);
         return (float)(Math.round(raw / this.step) * this.step);
      }

      protected void updateMessage() {
         this.setMessage(Component.literal(String.format(Locale.ROOT, "%s: %.2f", this.label, this.current())));
      }

      protected void applyValue() {
         ApgWireTuner.values[this.index] = this.current();
      }
   }
}
