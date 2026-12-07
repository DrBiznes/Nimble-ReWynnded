package com.jamino.nimblerewynnded.perspective;

import com.jamino.nimblerewynnded.camera.CameraCollision;
import com.jamino.nimblerewynnded.camera.CameraRelativeMovement;
import com.jamino.nimblerewynnded.camera.CrosshairAim;
import com.jamino.nimblerewynnded.camera.DetachedCamera;
import com.jamino.nimblerewynnded.camera.DetachedCameras;
import com.jamino.nimblerewynnded.config.NimbleConfig;
import com.jamino.nimblerewynnded.mixin.ClientInputAccessor;
import io.github.leawind.perspectiveapi.api.PerspectiveAPI;
import io.github.leawind.perspectiveapi.api.PerspectiveBehavior;
import io.github.leawind.perspectiveapi.api.PerspectiveContext;
import io.github.leawind.perspectiveapi.api.PerspectiveInfo;
import io.github.leawind.perspectiveapi.api.PerspectiveMath;
import io.github.leawind.perspectiveapi.api.PerspectiveState;
import net.minecraft.client.Minecraft;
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
 * Action camera, like the over-the-shoulder cameras of Guild Wars 2 or New World (and the Shoulder
 * Surfing mod): the camera sits behind one shoulder, the mouse turns the camera, a crosshair is drawn,
 * and the movement keys are relative to the camera.
 * <p>
 * In combat (for a while after any attack or use) the player faces whatever is under the crosshair and
 * strafes. Otherwise, with relaxed exploring on, they face the way they move, like free third person.
 * Either way {@link CrosshairAim} turns the player to the crosshair right before every click, including
 * clicks sent by Wynntils' spell macros.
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
    /** How quickly the camera slides to the other shoulder: half the way every this many milliseconds. */
    private static final double SHOULDER_SWAP_HALFLIFE_MS = 60;
    /** How quickly the camera moves back out after a wall pushed it in (it moves in instantly). */
    private static final double COLLISION_RECOVERY_HALFLIFE_MS = 100;

    /** Hide the player when the camera is closer to their eyes than this (a wall pushed it into their head)... */
    private static final double HIDE_PLAYER_DISTANCE = 0.8;
    /** ...and show them again once it is farther than this, so they don't flicker near the limit. */
    private static final double SHOW_PLAYER_DISTANCE = 1.0;
    /** With vertical smoothing, the camera never trails the eyes by more than this many blocks (e.g. while falling)... */
    private static final double MAX_VERTICAL_LAG = 1.0;
    /** ...and jumps straight to them after a bigger sudden move, such as a teleport. */
    private static final double VERTICAL_SNAP_DISTANCE = 3.0;

    private static volatile boolean available = true;
    /** Whether the camera is currently too close to the player to draw them. */
    private static volatile boolean cameraTooClose;

    // Camera angles in Minecraft's convention (degrees)
    private float pitch;
    private float yaw;
    private boolean needInit = true;

    /** Which side the camera is on right now: 1 = right shoulder, -1 = left, in between while swapping. */
    private double side;
    /** The camera's distance from the eyes after collision, eased back out after walls. NaN = not set yet. */
    private double smoothedDistance = Double.NaN;
    /** The height the camera follows with vertical smoothing; NaN = not set yet. */
    private double smoothedEyeY = Double.NaN;
    private long lastFrameNanos;

    /** Ticks of combat left: while above 0 the player faces the crosshair. */
    private int combatTicks;

    public ActionThirdPersonPerspective() {
        DetachedCameras.register(this);
    }

    /** Updated on client ticks; the action camera can't be used while riding. */
    public static void setAvailable(boolean value) {
        available = value;
    }

    /** Whether the crosshair should be drawn even though the camera is in third person. */
    public static boolean showsCrosshair() {
        return NimbleConfig.get().actionShowCrosshair && PerspectiveAPI.isCurrent(ID);
    }

    /** Whether an entity shouldn't be drawn: the player, while the camera is pressed into them. */
    public static boolean hidesEntity(Entity entity) {
        return cameraTooClose
                && entity == Minecraft.getInstance().player
                && NimbleConfig.get().actionHidePlayerWhenClose
                && PerspectiveAPI.isCurrent(ID);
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
        combatTicks = Math.round(NimbleConfig.get().actionCombatSeconds * 20);
    }

    @Override
    public void onInputTick(LocalPlayer player, ClientInput input) {
        NimbleConfig config = NimbleConfig.get();
        boolean inCombat = inCombat();
        if (combatTicks > 0) combatTicks--;
        // In combat the player is turned towards the crosshair every frame (afterCameraStateResolved),
        // and vanilla sends that rotation to the server later in this tick

        Vec2 move = input.getMoveVector(); // x = left, y = forward
        if (move.x == 0 && move.y == 0) return;

        Vec2 world = CameraRelativeMovement.toWorld(move, yaw);
        if (!inCombat) {
            // Exploring: turn towards the movement direction at a limited speed, and level out the head
            float turnSpeed = config.actionTurnSpeed;
            player.setYRot(Mth.approachDegrees(player.getYRot(), CameraRelativeMovement.yawOf(world), turnSpeed));
            player.setXRot(Mth.approach(player.getXRot(), 0f, turnSpeed));
        }
        // Walk relative to the camera. In combat the player's facing can differ from the camera's when the
        // crosshair is on something close, so the keys are converted rather than left as they are.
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
        NimbleConfig config = NimbleConfig.get();
        double targetSide = config.actionShoulder == NimbleConfig.Shoulder.RIGHT ? 1 : -1;

        long now = System.nanoTime();
        double frameMs = (now - lastFrameNanos) / 1.0e6;
        lastFrameNanos = now;

        if (needInit) {
            // Start behind the player, looking where they look
            pitch = Math.clamp(entity.getXRot(), -MAX_PITCH, MAX_PITCH);
            yaw = entity.getYRot();
            side = targetSide;
            smoothedDistance = Double.NaN;
            smoothedEyeY = Double.NaN;
            combatTicks = 0;
            frameMs = 0;
            needInit = false;
        }
        // Slide towards the chosen shoulder (after the Swap Shoulder key)
        side += (targetSide - side) * smoothing(frameMs, SHOULDER_SWAP_HALFLIFE_MS);

        Quaternionf rotation = PerspectiveMath.eulerDegToQuat(new Vector2f(pitch, yaw), new Quaternionf());
        Vec3 back = toVec3(PerspectiveMath.getBackward(rotation, new Vector3f()));
        Vec3 right = toVec3(PerspectiveMath.getRight(rotation, new Vector3f()));
        Vec3 up = toVec3(PerspectiveMath.getUp(rotation, new Vector3f()));

        // Where the camera wants to be, relative to the eyes: back, to the side and a little up
        Vec3 offset = back.scale(config.actionDistance)
                .add(right.scale(side * config.actionShoulderOffset))
                .add(up.scale(config.actionHeightOffset));
        double length = offset.length();
        Vec3 direction = offset.scale(1 / length);

        // The point the camera hangs from: the eyes, but with vertical smoothing it follows them up and down softly
        Vec3 pivot = smoothedPivot(entity, eye, frameMs, config.actionVerticalSmoothingMs);

        // Like Shoulder Surfing: one check along the whole offset, so walls beside the player pull the
        // camera in too. Move in at once when blocked and ease back out, so the view doesn't jitter.
        double clear = CameraCollision.clearDistance(entity.level(), entity, pivot, direction, length);
        if (Double.isNaN(smoothedDistance) || clear < smoothedDistance) {
            smoothedDistance = clear;
        } else {
            smoothedDistance += (clear - smoothedDistance) * smoothing(frameMs, COLLISION_RECOVERY_HALFLIFE_MS);
        }

        if (smoothedDistance < HIDE_PLAYER_DISTANCE) {
            cameraTooClose = true;
        } else if (smoothedDistance > SHOW_PLAYER_DISTANCE) {
            cameraTooClose = false;
        }

        Vec3 position = pivot.add(direction.scale(smoothedDistance));
        state.position().set(position.x, position.y, position.z);
        state.rotation().set(rotation);
        // The FOV is left as vanilla computed it, so the player's FOV setting and effects apply
    }

    @Override
    public void afterCameraStateResolved(PerspectiveState state, PerspectiveContext context) {
        CrosshairAim.onCameraResolved(state);
        // In combat, turn the player towards the crosshair every frame, like vanilla mouse turning,
        // so the player model follows a fast-turning camera smoothly
        LocalPlayer player = Minecraft.getInstance().player;
        if (inCombat() && player != null && context.cameraEntity() == player) {
            CrosshairAim.faceCrosshairSmoothly(player, context.partialTicks());
        }
    }

    /** In combat the player faces the crosshair; otherwise (relaxed exploring) they face the way they move. */
    private boolean inCombat() {
        return combatTicks > 0 || !NimbleConfig.get().actionRelaxedExploring;
    }

    @Override
    public void onDeactivate() {
        cameraTooClose = false;
        CrosshairAim.reset();
    }

    /**
     * The point the camera hangs from. Without vertical smoothing that's the eyes. With it, its height eases
     * towards the eyes' height, so jumps, landings and steps look less bouncy; side to side it always follows
     * the eyes exactly, so strafing and movement spells stay snappy.
     */
    private Vec3 smoothedPivot(Entity entity, Vec3 eye, double frameMs, int halfLifeMs) {
        if (halfLifeMs <= 0 || Double.isNaN(smoothedEyeY) || Math.abs(eye.y - smoothedEyeY) > VERTICAL_SNAP_DISTANCE) {
            smoothedEyeY = eye.y;
            return eye;
        }
        smoothedEyeY += (eye.y - smoothedEyeY) * smoothing(frameMs, halfLifeMs);
        smoothedEyeY = Math.clamp(smoothedEyeY, eye.y - MAX_VERTICAL_LAG, eye.y + MAX_VERTICAL_LAG);

        // Don't hang the camera from inside a floor or ceiling (e.g. right after dropping through a gap)
        double dy = smoothedEyeY - eye.y;
        if (Math.abs(dy) < 1.0e-4) return eye;
        Vec3 vertical = new Vec3(0, Math.signum(dy), 0);
        double clear = CameraCollision.clearDistance(entity.level(), entity, eye, vertical, Math.abs(dy));
        return eye.add(vertical.scale(clear));
    }

    /** The fraction of the remaining way to move this frame, for an ease that halves the gap every halfLife ms. */
    private static double smoothing(double frameMs, double halfLifeMs) {
        return 1 - Math.pow(0.5, Math.max(0, frameMs) / halfLifeMs);
    }

    private static Vec3 toVec3(Vector3f vector) {
        return new Vec3(vector.x, vector.y, vector.z);
    }

    // endregion
}
