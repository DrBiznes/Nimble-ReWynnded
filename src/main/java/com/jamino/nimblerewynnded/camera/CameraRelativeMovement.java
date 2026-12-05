package com.jamino.nimblerewynnded.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;

/**
 * Maths for making the movement keys relative to a detached camera.
 * <p>
 * Move vectors use Minecraft's convention: x = left, y = forward. World directions are
 * returned as a Vec2 holding the world X and Z components (x = X, y = Z).
 */
public final class CameraRelativeMovement {
    private CameraRelativeMovement() {
    }

    /** The direction in the world that a move vector points to, if "forward" is where the camera looks. */
    public static Vec2 toWorld(Vec2 move, float cameraYawDeg) {
        float yaw = cameraYawDeg * Mth.DEG_TO_RAD;
        float worldX = move.x * Mth.cos(yaw) - move.y * Mth.sin(yaw);
        float worldZ = move.x * Mth.sin(yaw) + move.y * Mth.cos(yaw);
        return new Vec2(worldX, worldZ);
    }

    /** The move vector that walks in a world direction, for a player facing {@code playerYawDeg}. */
    public static Vec2 toPlayerRelative(Vec2 world, float playerYawDeg) {
        float yaw = playerYawDeg * Mth.DEG_TO_RAD;
        float left = world.x * Mth.cos(yaw) + world.y * Mth.sin(yaw);
        float forward = -world.x * Mth.sin(yaw) + world.y * Mth.cos(yaw);
        return new Vec2(left, forward);
    }

    /** The yaw (in degrees, Minecraft's convention) that faces a world direction. */
    public static float yawOf(Vec2 world) {
        return (float) Math.toDegrees(Math.atan2(-world.x, world.y));
    }
}
