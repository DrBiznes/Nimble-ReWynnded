package com.jamino.nimblerewynnded.camera;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Keeps detached cameras out of walls, the same way vanilla's third person does. */
public final class CameraCollision {
    /** Half-size of the box swept from the start point to the camera, like vanilla's third person. */
    private static final double RADIUS = 0.1;

    private CameraCollision() {
    }

    /**
     * How far the camera can move from {@code from} along {@code direction} before hitting a block.
     * Casts 8 rays from the corners of a small box around {@code from}, like vanilla.
     *
     * @param direction a unit vector
     * @return a distance between 0 and {@code maxDistance}
     */
    public static double clearDistance(Level level, Entity entity, Vec3 from, Vec3 direction, double maxDistance) {
        double result = maxDistance;
        for (int i = 0; i < 8; i++) {
            Vec3 offset = new Vec3(
                    ((i & 1) * 2 - 1) * RADIUS,
                    ((i >> 1 & 1) * 2 - 1) * RADIUS,
                    ((i >> 2 & 1) * 2 - 1) * RADIUS);
            Vec3 start = from.add(offset);
            Vec3 end = start.add(direction.scale(maxDistance));
            HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) {
                result = Math.min(result, hit.getLocation().distanceTo(start));
            }
        }
        return result;
    }
}
