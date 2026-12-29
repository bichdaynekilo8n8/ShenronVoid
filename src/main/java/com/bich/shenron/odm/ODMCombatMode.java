package com.bich.shenron.odm;

import com.bich.shenron.ShenronMod;
import com.bich.shenron.odm.network.ODMHookUpdatePayload.Aim;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = ShenronMod.MODID, value = Dist.CLIENT)
public final class ODMCombatMode {
    private static CameraType savedCamera;
    private static boolean shiftLocked;
    private static float cursorX, cursorY, zoom = 4, previousZoom = 4, zoomTarget = 4;

    private ODMCombatMode() {}

    static boolean enabled() { return savedCamera != null; }

    static void toggle(Minecraft game) {
        if (enabled()) {
            reset();
        } else if (game.player != null && !game.player.isPassenger() && OdmHarness.isGear(OdmHarness.getGear(game.player))) {
            savedCamera = game.options.getCameraType();
            game.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
    }

    static void shiftLock() {
        if (!enabled()) return;
        shiftLocked = !shiftLocked;
        if (shiftLocked) cursorX = cursorY = 0;
    }

    static void tick(Minecraft game) {
        if (!enabled()) return;
        if (game.player == null || !game.player.isAlive() || game.player.isPassenger()
                || !OdmHarness.isGear(OdmHarness.getGear(game.player))) {
            reset();
            return;
        }
        previousZoom = zoom;
        zoom = Math.abs(zoom - zoomTarget) < 0.01F ? zoomTarget : Mth.lerp(0.45F, zoom, zoomTarget);
    }

    public static boolean cursorCaptured() {
        var game = Minecraft.getInstance();
        return enabled() && !shiftLocked && game.screen == null && game.getCameraEntity() == game.player && !rightMouse(game);
    }

    private static boolean rightMouse(Minecraft game) {
        return GLFW.glfwGetMouseButton(game.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    public static void moveCursor(double dx, double dy) {
        var window = Minecraft.getInstance().getWindow();
        double horizontal = window.getGuiScaledWidth() * 0.45;
        double vertical = window.getGuiScaledHeight() * 0.45;
        cursorX = (float) Math.clamp(cursorX + dx * 0.35, -horizontal, horizontal);
        cursorY = (float) Math.clamp(cursorY + dy * 0.35, -vertical, vertical);
    }

    public static boolean scroll(long window, double y) {
        var game = Minecraft.getInstance();
        if (!enabled() || game.screen != null || game.getWindow().getWindow() != window) return false;
        zoomTarget = Math.clamp(zoomTarget - Math.signum((float) y) * 0.5F, 1, 16);
        return true;
    }

    public static boolean panning(net.minecraft.world.entity.Entity entity) {
        return enabled() && shiftLocked && entity == Minecraft.getInstance().player;
    }

    static Aim aim(LocalPlayer player) {
        var game = Minecraft.getInstance();
        var camera = game.gameRenderer.getMainCamera();
        if (!camera.isInitialized() || camera.getEntity() != player) return null;
        boolean cursor = cursorCaptured() && (Math.abs(cursorX) >= 0.5F || Math.abs(cursorY) >= 0.5F);
        if (!camera.isDetached() && !cursor) return null;

        Vec3 direction = player.getLookAngle();
        if (cursor) {
            double scale = 2 * Math.tan(Math.toRadians(game.options.fov().get()) / 2)
                    / game.getWindow().getGuiScaledHeight();
            direction = new Vec3(camera.getLookVector())
                    .add(new Vec3(camera.getLeftVector()).scale(-cursorX * scale))
                    .add(new Vec3(camera.getUpVector()).scale(-cursorY * scale)).normalize();
        }
        // Screen shake and roll do not change player pitch. Danny's base ODM pitch offset is zero.
        return new Aim(camera.getPosition().subtract(player.getEyePosition()), direction);
    }

    @SubscribeEvent static void cameraDistance(CalculateDetachedCameraDistanceEvent event) {
        var game = Minecraft.getInstance();
        if (enabled() && event.getCamera().getEntity() == game.player) {
            event.setDistance(Mth.lerp(game.getTimer().getGameTimeDeltaPartialTick(false), previousZoom, zoom));
        }
    }

    @SubscribeEvent static void crosshair(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(VanillaGuiLayers.CROSSHAIR) || !enabled()) return;
        var game = Minecraft.getInstance();
        if (game.getCameraEntity() != game.player || game.options.hideGui || game.screen != null) return;
        var gui = event.getGuiGraphics();
        int x = gui.guiWidth() / 2 + (cursorCaptured() ? Math.round(cursorX) : 0);
        int y = gui.guiHeight() / 2 + (cursorCaptured() ? Math.round(cursorY) : 0);
        gui.fill(x - 4, y, x + 5, y + 1, 0xFFEDEDED);
        gui.fill(x, y - 4, x + 1, y + 5, 0xFFEDEDED);
        event.setCanceled(true);
    }

    static void reset() {
        if (savedCamera != null) Minecraft.getInstance().options.setCameraType(savedCamera);
        savedCamera = null;
        shiftLocked = false;
        cursorX = cursorY = 0;
        zoom = previousZoom = zoomTarget = 4;
    }
}
