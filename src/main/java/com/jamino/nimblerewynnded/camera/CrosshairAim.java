package com.jamino.nimblerewynnded.camera;

import com.jamino.nimblerewynnded.NimbleRewynnded;
import com.jamino.nimblerewynnded.mixin.KeyMappingAccessor;
import com.jamino.nimblerewynnded.mixin.LocalPlayerAccessor;
import com.jamino.nimblerewynnded.mixin.MinecraftAccessor;
import io.github.leawind.perspectiveapi.api.PerspectiveMath;
import io.github.leawind.perspectiveapi.api.PerspectiveState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Aiming for detached cameras: answers "which way must the player face to hit what's under the crosshair?"
 * and makes sure every click reaches the server with the player facing that way.
 * <p>
 * Wynncraft sends spells and attacks wherever the server thinks the player faces, so before an attack,
 * item use or Wynntils macro click is sent, the player is turned towards the crosshair and the new
 * rotation is sent right away. Only one detached camera is active at a time, so the state is shared.
 */
public final class CrosshairAim {
    /** Perspective trait for cameras that need click aiming; their behavior implements {@link DetachedCamera}. */
    public static final String TRAIT = NimbleRewynnded.MOD_ID + ":crosshair_aim";

    private static final double AIM_RANGE = 64;
    /**
     * The closest a block (or empty air) under the crosshair is aimed at, in blocks along the crosshair ray.
     * The camera is beside the player, so for a point right next to them the direction from their eyes swings
     * wildly as the crosshair moves (pressed against a wall, sweeping past a block edge). Aiming a bit further
     * along the same line keeps it steady: with a 0.75 block shoulder offset it's at most about 20° off the
     * camera's direction.
     */
    private static final double MIN_BLOCK_AIM_DEPTH = 2.0;
    /**
     * The closest a mob under the crosshair is aimed at. Lower than for blocks, so a mob right next to the
     * player is still aimed at directly and melee hits it.
     */
    private static final double MIN_ENTITY_AIM_DEPTH = 1.0;

    // The camera as last rendered (client thread only)
    private static Vec3 lastCameraPosition;
    private static Vec3 lastCameraForward;
    /**
     * The rotation (x = yaw, y = pitch) that faces the crosshair, updated once per tick on the client
     * thread. Read by clicks sent from other threads, which must not raycast the world themselves.
     */
    private static volatile Vec2 crosshairRotation;
    private static int crosshairRotationTick = -1;

    /**
     * How quickly the smoothed aim distance follows the real one: half the way every this many milliseconds.
     * With the camera beside the player, the angle from the eyes to the crosshair target depends on how far
     * away the target is, so sweeping across near and far things would make the head snap without this.
     */
    private static final double AIM_DEPTH_HALFLIFE_MS = 50;
    /** If smooth facing hasn't run for this long, the next call starts from the real aim distance. */
    private static final long SMOOTH_RESTART_NANOS = 200_000_000L;
    /** Natural log of the smoothed aim distance (smoothing in log space treats 2→4 blocks like 32→64). */
    private static double smoothedLogDepth = Double.NaN;
    private static long lastSmoothNanos;

    private CrosshairAim() {
    }

    // region called by detached cameras

    /** Call from {@code afterCameraStateResolved}: remembers the rendered camera for aiming. */
    public static void onCameraResolved(PerspectiveState state) {
        lastCameraPosition = new Vec3(state.position().x(), state.position().y(), state.position().z());
        Vector3f forward = PerspectiveMath.getForward(state.rotation(), new Vector3f());
        lastCameraForward = new Vec3(forward.x, forward.y, forward.z).normalize();

        // Keep the crosshair aim current for clicks sent from other threads (once per tick is enough)
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.tickCount != crosshairRotationTick) {
            crosshairRotationTick = player.tickCount;
            Vec2 aim = computeCrosshairRotation(player);
            if (aim != null) crosshairRotation = aim;
        }
    }

    /** Call from {@code onDeactivate}: forgets the camera so a stale aim is never used. */
    public static void reset() {
        lastCameraPosition = null;
        lastCameraForward = null;
        crosshairRotation = null;
        crosshairRotationTick = -1;
        smoothedLogDepth = Double.NaN;
    }

    /**
     * Turns the player towards the crosshair smoothly; call every frame (client thread), after
     * {@link #onCameraResolved}. Turns the way vanilla mouse turning does, also moving the previous-tick
     * rotation, so the player model follows the camera without lagging or stepping 20 times a second.
     * The aim distance is eased, so the head doesn't snap when the crosshair sweeps from near to far things.
     * Clicks still aim at the exact crosshair target (see {@link #beforeHandleKeybinds}).
     */
    public static void faceCrosshairSmoothly(LocalPlayer player, float partialTick) {
        Vec3 cameraPosition = lastCameraPosition;
        Vec3 cameraForward = lastCameraForward;
        if (cameraPosition == null || cameraForward == null) return;
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 start = rayStart(eye, cameraPosition, cameraForward);
        Vec3 target = findCrosshairTarget(player, start, cameraForward);
        double logDepth = Math.log(Math.max(0.5, start.distanceTo(target)));

        long now = System.nanoTime();
        if (Double.isNaN(smoothedLogDepth) || now - lastSmoothNanos > SMOOTH_RESTART_NANOS) {
            smoothedLogDepth = logDepth;
        } else {
            double frameMs = (now - lastSmoothNanos) / 1.0e6;
            smoothedLogDepth += (logDepth - smoothedLogDepth) * (1 - Math.pow(0.5, frameMs / AIM_DEPTH_HALFLIFE_MS));
        }
        lastSmoothNanos = now;

        Vec2 aim = rotationTowards(eye, start.add(cameraForward.scale(Math.exp(smoothedLogDepth))));
        if (aim == null) return;
        // Like Entity#turn: move the previous rotations by the same amount, so this frame already shows it
        float dYaw = Mth.wrapDegrees(aim.x - player.getYRot());
        float dPitch = aim.y - player.getXRot();
        player.setYRot(player.getYRot() + dYaw);
        player.yRotO += dYaw;
        player.setXRot(player.getXRot() + dPitch);
        player.xRotO += dPitch;
        player.setYHeadRot(player.getYHeadRot() + dYaw);
        player.yHeadRotO += dYaw;
    }

    /**
     * Turns the player to face whatever is under the crosshair (client thread).
     *
     * @return false if the camera hasn't been rendered yet
     */
    public static boolean faceCrosshair(LocalPlayer player) {
        Vec2 aim = computeCrosshairRotation(player);
        if (aim == null) return false;
        crosshairRotation = aim;
        setRotation(player, aim.x, aim.y);
        return true;
    }

    // endregion

    // region called by mixins

    /**
     * Called at the start of Minecraft#handleKeybinds, before clicks are sent to the server.
     * If the player is attacking or using an item, turns them to face the crosshair and tells the
     * server right away, because the regular rotation update is only sent later in the tick.
     */
    public static void beforeHandleKeybinds(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null) return;
        DetachedCamera camera = DetachedCameras.current();
        if (camera == null) return;
        if (!isPressed(minecraft.options.keyAttack) && !isPressed(minecraft.options.keyUse)) return;

        if (!aimAndSendRotation(player, camera)) return;
        // Recompute what the player is looking at, so this tick's click targets the new direction
        ((MinecraftAccessor) minecraft).invokePick(1.0f);
    }

    /**
     * Called for every packet the client sends to the server. Click packets that don't come from the
     * attack/use keys, such as Wynntils' spell macros (which send punch and use-item packets directly,
     * from their own thread), turn the player to face the crosshair first, so macro-cast spells also
     * go where the camera aims.
     *
     * @return the packet to send instead: a use-item packet carries the player's rotation, so it is
     *     rebuilt with the new one; any other packet is returned unchanged
     */
    public static Packet<?> beforePacketSent(Packet<?> packet) {
        if (!(packet instanceof ServerboundPunchPacket) && !(packet instanceof ServerboundUseItemPacket)) {
            return packet;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) return packet;
        DetachedCamera camera = DetachedCameras.current();
        if (camera == null) return packet;

        float aimYaw;
        float aimPitch;
        if (minecraft.isSameThread()) {
            if (!aimAndSendRotation(player, camera)) return packet;
            aimYaw = player.getYRot();
            aimPitch = player.getXRot();
        } else {
            // Sent from another thread (Wynntils' spell caster): use the aim worked out on the client thread,
            // tell the server now, and turn the player on the client thread
            Vec2 aim = crosshairRotation;
            if (aim == null) return packet;
            aimYaw = aim.x;
            aimPitch = aim.y;
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    aimYaw, aimPitch, player.onGround(), player.horizontalCollision));
            minecraft.execute(() -> applyAim(player, camera, aim.x, aim.y));
        }

        if (packet instanceof ServerboundUseItemPacket use
                && (use.yRot() != aimYaw || use.xRot() != aimPitch)) {
            return new ServerboundUseItemPacket(use.hand(), use.sequence(), aimYaw, aimPitch);
        }
        return packet;
    }

    // endregion

    /** Client thread: turns the player to a rotation the server has already been sent. */
    private static void applyAim(LocalPlayer player, DetachedCamera camera, float aimYaw, float aimPitch) {
        if (DetachedCameras.current() != camera || Minecraft.getInstance().player != player) return;
        camera.onAimed();
        setRotation(player, aimYaw, aimPitch);
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        accessor.setYRotLast(aimYaw);
        accessor.setXRotLast(aimPitch);
    }

    /**
     * Turns the player to face the crosshair and tells the server the new rotation right away,
     * because the regular rotation update is only sent later in the tick.
     *
     * @return false if the camera hasn't been rendered yet
     */
    private static boolean aimAndSendRotation(LocalPlayer player, DetachedCamera camera) {
        camera.onAimed();
        if (!faceCrosshair(player)) return false;

        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        if (player.getYRot() != accessor.getYRotLast() || player.getXRot() != accessor.getXRotLast()) {
            // Set first: this send passes through beforePacketSent, which ignores rotation packets anyway
            accessor.setYRotLast(player.getYRot());
            accessor.setXRotLast(player.getXRot());
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), player.onGround(), player.horizontalCollision));
        }
        return true;
    }

    private static boolean isPressed(KeyMapping key) {
        return key.isDown() || ((KeyMappingAccessor) key).getClickCount() > 0;
    }

    private static void setRotation(LocalPlayer player, float yRot, float xRot) {
        // Keep the yaw continuous (e.g. 190° rather than -170°), like vanilla mouse turning does,
        // so nothing that interpolates the rotation sees a sudden full turn
        float continuousYRot = player.getYRot() + Mth.wrapDegrees(yRot - player.getYRot());
        player.setYRot(continuousYRot);
        player.setXRot(xRot);
        player.setYHeadRot(continuousYRot);
    }

    /**
     * The rotation (x = yaw, y = pitch) that makes the player face whatever is under the crosshair.
     *
     * @return null if the camera hasn't been rendered yet
     */
    private static Vec2 computeCrosshairRotation(LocalPlayer player) {
        Vec3 cameraPosition = lastCameraPosition;
        Vec3 cameraForward = lastCameraForward;
        if (cameraPosition == null || cameraForward == null) return null;
        Vec3 eye = player.getEyePosition();
        return rotationTowards(eye, findCrosshairTarget(player, rayStart(eye, cameraPosition, cameraForward), cameraForward));
    }

    /** The rotation (x = yaw, y = pitch) that looks from {@code eye} at {@code target}, or null if they're the same point. */
    private static Vec2 rotationTowards(Vec3 eye, Vec3 target) {
        Vec3 dir = target.subtract(eye);
        if (dir.lengthSqr() < 1.0e-6) return null;
        float yRot = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float xRot = Math.clamp((float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())), -90f, 90f);
        return new Vec2(yRot, xRot);
    }

    /**
     * Where the crosshair ray starts: on the camera's line of sight, level with the player, so blocks and
     * mobs between the camera and the player are ignored.
     */
    private static Vec3 rayStart(Vec3 eye, Vec3 cameraPosition, Vec3 cameraForward) {
        double skip = Math.max(0, eye.subtract(cameraPosition).dot(cameraForward));
        return cameraPosition.add(cameraForward.scale(skip));
    }

    /**
     * Casts the crosshair ray from {@code start} and returns the point to aim at: the first block or entity
     * it hits, but never closer than a minimum distance along the ray (see {@link #MIN_BLOCK_AIM_DEPTH}).
     */
    private static Vec3 findCrosshairTarget(LocalPlayer player, Vec3 start, Vec3 cameraForward) {
        Vec3 end = start.add(cameraForward.scale(AIM_RANGE));

        HitResult blockHit = player.level().clip(
                new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (blockHit.getType() != HitResult.Type.MISS) {
            end = blockHit.getLocation();
        }

        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(player, start, end,
                new AABB(start, end).inflate(1.0),
                entity -> entity != player && !entity.isSpectator() && entity.isPickable(),
                start.distanceToSqr(end));
        if (entityHit != null) {
            return atLeast(start, cameraForward, entityHit.getLocation(), MIN_ENTITY_AIM_DEPTH);
        }
        return atLeast(start, cameraForward, end, MIN_BLOCK_AIM_DEPTH);
    }

    /** {@code point}, or the point {@code minDepth} along the ray if {@code point} is closer than that. */
    private static Vec3 atLeast(Vec3 start, Vec3 direction, Vec3 point, double minDepth) {
        double depth = point.subtract(start).dot(direction);
        return depth >= minDepth ? point : start.add(direction.scale(minDepth));
    }
}
