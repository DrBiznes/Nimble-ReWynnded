package com.jamino.nimblerewynnded.camera;

import io.github.leawind.perspectiveapi.api.Perspective;
import io.github.leawind.perspectiveapi.api.PerspectiveAPI;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds the detached camera that is currently active, if any, and passes input to it.
 * The mixins call this instead of a specific perspective.
 */
public final class DetachedCameras {
    private static final Map<String, DetachedCamera> CAMERAS = new ConcurrentHashMap<>();

    private DetachedCameras() {
    }

    public static void register(DetachedCamera camera) {
        CAMERAS.put(camera.id(), camera);
    }

    /**
     * The detached camera whose perspective is currently active, or null if the current
     * perspective doesn't have the {@link CrosshairAim#TRAIT} trait (first person, vanilla third person, ...).
     * Safe to call from any thread.
     */
    public static @Nullable DetachedCamera current() {
        if (CAMERAS.isEmpty() || !PerspectiveAPI.isEnabled()) return null;
        Perspective perspective;
        try {
            perspective = PerspectiveAPI.getCurrent();
        } catch (IllegalStateException e) {
            return null; // Perspective API isn't ready yet
        }
        if (perspective == null || !perspective.info().hasTrait(CrosshairAim.TRAIT)) return null;
        return CAMERAS.get(perspective.info().id());
    }

    /** Returns true if the mouse movement turned a detached camera instead of the player. */
    public static boolean onMouseTurn(double dx, double dy) {
        DetachedCamera camera = current();
        if (camera == null) return false;
        camera.onMouseTurn(dx, dy);
        return true;
    }

    /** Called right after the movement keys are read each tick. */
    public static void onInputTick(LocalPlayer player, ClientInput input) {
        DetachedCamera camera = current();
        if (camera != null) {
            camera.onInputTick(player, input);
        }
    }
}
