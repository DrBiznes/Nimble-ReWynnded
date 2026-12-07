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
 * Free third person: the camera orbits the player and the mouse only turns the camera.
 * The player turns towards the direction they move in, and movement keys are relative to the camera.
 * Attacking or using an item turns the player to face whatever is under the crosshair (see
 * {@link CrosshairAim}), so spells and attacks go where the camera aims. The camera distance is a setting.
 * <p>
 * Not used while riding: steering a mount needs the rider to face forward, so it is unavailable
 * then and Perspective API falls back to vanilla third person.
 * <p>
 * Based on Leawind's Perspective API Demo (MIT).
 * Loaded by Perspective API through {@link java.util.ServiceLoader}.
 */
@PerspectiveInfo.Declaration(
        id = FreeThirdPersonPerspective.ID,
        priority = 10,
        switchable = false,
        baseType = PerspectiveBehavior.BaseType.THIRD_PERSON_BACK,
        traits = {"third_person", "controllable", CrosshairAim.TRAIT})
public final class FreeThirdPersonPerspective implements PerspectiveBehavior, DetachedCamera {
    public static final String ID = "nimblerewynnded.free_third_person";

    /** Same factor vanilla uses to turn mouse movement into degrees. */
    private static final float MOUSE_ROTATION_SCALE = 0.15f;
    private static final float MAX_PITCH = 89.9f;

    private static volatile boolean available = true;

    // Camera orbit angles in Minecraft's convention (degrees)
    private float pitch;
    private float yaw;
    private boolean needInit = true;

    /** Ticks left during which the player keeps facing the crosshair after an attack or use. */
    private int aimTicks;

    public FreeThirdPersonPerspective() {
        DetachedCameras.register(this);
    }

    /** Updated on client ticks; free third person can't be used while riding. */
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
        pitch = Math.clamp(pitch + (float) dy * MOUSE_ROTATION_SCALE, -MAX_PITCH, MAX_PITCH);
    }

    @Override
    public void onAimed() {
        aimTicks = NimbleConfig.get().freeCameraAimTicks;
    }

    @Override
    public void onInputTick(LocalPlayer player, ClientInput input) {
        boolean aiming = aimTicks > 0;
        if (aiming) {
            aimTicks--;
            CrosshairAim.faceCrosshair(player);
        }

        Vec2 move = input.getMoveVector(); // x = left, y = forward
        if (move.x == 0 && move.y == 0) return;

        Vec2 world = CameraRelativeMovement.toWorld(move, yaw);
        if (!aiming) {
            // Turn towards the movement direction at a limited speed, and level out the head
            float turnSpeed = NimbleConfig.get().freeCameraTurnSpeed;
            player.setYRot(Mth.approachDegrees(player.getYRot(), CameraRelativeMovement.yawOf(world), turnSpeed));
            player.setXRot(Mth.approach(player.getXRot(), 0f, turnSpeed));
        }
        // Express the world direction relative to where the player now faces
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
            pitch = Math.clamp(entity.getXRot(), -MAX_PITCH, MAX_PITCH);
            yaw = entity.getYRot();
            aimTicks = 0;
            needInit = false;
        }
        double distance = NimbleConfig.get().freeCameraDistance;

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
