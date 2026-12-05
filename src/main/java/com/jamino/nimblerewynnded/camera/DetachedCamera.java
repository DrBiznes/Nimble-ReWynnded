package com.jamino.nimblerewynnded.camera;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;

/**
 * A perspective whose camera can face a different way than the player, so the mouse turns the
 * camera and clicks have to turn the player towards the crosshair first (see {@link CrosshairAim}).
 * <p>
 * Implementations register themselves with {@link DetachedCameras#register} and declare the
 * {@link CrosshairAim#TRAIT} trait. All methods are called on the client thread.
 */
public interface DetachedCamera {
    /** The perspective ID this camera belongs to. */
    String id();

    /** Mouse movement, already scaled by the mouse sensitivity, that should turn the camera. */
    void onMouseTurn(double dx, double dy);

    /** Called each tick right after the movement keys are read, so they can be made camera-relative. */
    void onInputTick(LocalPlayer player, ClientInput input);

    /** Called when an attack, use or macro click is about to turn the player towards the crosshair. */
    void onAimed();
}
