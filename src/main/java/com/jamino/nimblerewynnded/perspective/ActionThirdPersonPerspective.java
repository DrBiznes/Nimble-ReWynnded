package com.jamino.nimblerewynnded.perspective;

import com.jamino.nimblerewynnded.camera.CameraCollision;
import com.jamino.nimblerewynnded.camera.CameraRelativeMovement;
import com.jamino.nimblerewynnded.camera.CrosshairAim;
import com.jamino.nimblerewynnded.camera.DetachedCamera;
import com.jamino.nimblerewynnded.camera.DetachedCameras;
import com.jamino.nimblerewynnded.config.NimbleConfig;
import com.jamino.nimblerewynnded.mixin.ClientInputAccessor;
import io.github.leawind.perspectiveapi.api.PerspectiveBehavior;
import io.github.leawind.perspectiveapi.api.PerspectiveContext;
import io.github.leawind.perspectiveapi.api.PerspectiveInfo;
import io.github.leawind.perspectiveapi.api.PerspectiveMath;
import io.github.leawind.perspectiveapi.api.PerspectiveState;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Action camera, like the action cameras of Guild Wars 2 or New World: the mouse turns the camera,
 * the player always faces whatever is under the crosshair, and the movement keys are relative to the
 * camera, so the player strafes.
 * <p>
 * Because the player already faces the crosshair every tick, the server always has the right rotation
 * before any click, including clicks sent by Wynntils' spell macros. {@link CrosshairAim} still re-aims
 * right before each click, for mouse movement since the last tick.
 * <p>
 * Not used while riding (Wynncraft disables attacks on mounts): it is unavailable then and Perspective API
 * falls back to vanilla third person.
 * <p>
 * Loaded by Perspective API through {@link java.util.ServiceLoader}.
 */
@PerspectiveInfo.Declaration(
        id = ActionThirdPersonPerspective.ID,
        priority = 11,
        switchable = false,
        baseType = PerspectiveBehavior.BaseType.THIRD_PERSON_BACK,
        traits = {"third_person", "controllable", CrosshairAim.TRAIT})
public final class ActionThirdPersonPerspective implements PerspectiveBehavior, DetachedCamera {
    public static final String ID = "nimblerewynnded.action_third_person";

    /** Same factor vanilla uses to turn mouse movement into degrees. */
    private static final float MOUSE_ROTATION_SCALE = 0.15f;
    private static final float MAX_PITCH = 89.9f;

    private static volatile boolean available = true;

    // Camera angles in Minecraft's convention (degrees)
    private float pitch;
    private float yaw;
    private boolean needInit = true;

    public ActionThirdPersonPerspective() {
        DetachedCameras.register(this);
    }

    /** Updated on client ticks; the action camera can't be used while riding. */
    public static void setAvailable(boolean value) {
        available = value;
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    // region input (DetachedCamera)

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void onMouseTurn(double dx, double dy) {
        yaw += (float) dx * MOUSE_ROTATION_SCALE;
        pitch = Mth.clamp(pitch + (float) dy * MOUSE_ROTATION_SCALE, -MAX_PITCH, MAX_PITCH);
    }

    @Override
    public void onAimed() {
        // The player faces the crosshair all the time, so there is nothing extra to do
    }

    @Override
    public void onInputTick(LocalPlayer player, ClientInput input) {
        // Face the crosshair every tick; vanilla sends the rotation to the server later in this tick
        CrosshairAim.faceCrosshair(player);

        Vec2 move = input.getMoveVector(); // x = left, y = forward
        if (move.x == 0 && move.y == 0) return;
        // Walk relative to the camera. The player's facing can differ from the camera's when the
        // crosshair is on something close, so the keys are converted rather than left as they are.
        Vec2 world = CameraRelativeMovement.toWorld(move, yaw);
        ((ClientInputAccessor) input).setMoveVector(CameraRelativeMovement.toPlayerRelative(world, player.getYRot()));
    }

    // endregion

    // region camera

    @Override
    public void onActivate() {
        needInit = true;
    }

    @Override
    public void computeCameraState(PerspectiveState.Mutable state, PerspectiveContext context) {
        Entity entity = context.cameraEntity();
        Vec3 eye = entity.getEyePosition(context.partialTicks());

        if (needInit) {
            // Start behind the player, looking where they look
            pitch = Mth.clamp(entity.getXRot(), -MAX_PITCH, MAX_PITCH);
            yaw = entity.getYRot();
            needInit = false;
        }
        double distance = NimbleConfig.get().actionDistance;

        Quaternionf rotation = PerspectiveMath.eulerDegToQuat(new Vector2f(pitch, yaw), new Quaternionf());
        Vector3f backward = PerspectiveMath.getBackward(rotation, new Vector3f());
        Vec3 back = new Vec3(backward.x, backward.y, backward.z);
        double clearDistance = CameraCollision.clearDistance(entity.level(), entity, eye, back, distance);

        Vec3 position = eye.add(back.scale(clearDistance));
        state.position().set(position.x, position.y, position.z);
        state.rotation().set(rotation);
        // The FOV is left as vanilla computed it, so the player's FOV setting and effects apply
    }

    @Override
    public void afterCameraStateResolved(PerspectiveState state, PerspectiveContext context) {
        CrosshairAim.onCameraResolved(state);
    }

    @Override
    public void onDeactivate() {
        CrosshairAim.reset();
    }

    // endregion
}
