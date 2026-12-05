package com.jamino.nimblerewynnded.camera;

import com.jamino.nimblerewynnded.NimbleRewynnded;
import com.jamino.nimblerewynnded.mixin.KeyMappingAccessor;
import com.jamino.nimblerewynnded.mixin.LocalPlayerAccessor;
import io.github.leawind.perspectiveapi.api.PerspectiveMath;
import io.github.leawind.perspectiveapi.api.PerspectiveState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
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

    // The camera as last rendered (client thread only)
    private static Vec3 lastCameraPosition;
    private static Vec3 lastCameraForward;
    /**
     * The rotation (x = yaw, y = pitch) that faces the crosshair, updated once per tick on the client
     * thread. Read by clicks sent from other threads, which must not raycast the world themselves.
     */
    private static volatile Vec2 crosshairRotation;
    private static int crosshairRotationTick = -1;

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
        minecraft.gameRenderer.pick(1.0f);
    }

    /**
     * Called for every packet the client sends to the server. Click packets that don't come from the
     * attack/use keys, such as Wynntils' spell macros (which send swing and use-item packets directly,
     * from their own thread), turn the player to face the crosshair first, so macro-cast spells also
     * go where the camera aims.
     *
     * @return the packet to send instead: a use-item packet carries the player's rotation, so it is
     *     rebuilt with the new one; any other packet is returned unchanged
     */
    public static Packet<?> beforePacketSent(Packet<?> packet) {
        if (!(packet instanceof ServerboundSwingPacket) && !(packet instanceof ServerboundUseItemPacket)) {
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
                && (use.getYRot() != aimYaw || use.getXRot() != aimPitch)) {
            return new ServerboundUseItemPacket(use.getHand(), use.getSequence(), aimYaw, aimPitch);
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
        player.setYRot(yRot);
        player.setXRot(xRot);
        player.setYHeadRot(yRot);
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
        Vec3 dir = findCrosshairTarget(player, eye, cameraPosition, cameraForward).subtract(eye);
        if (dir.lengthSqr() < 1.0e-6) return null;
        float yRot = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float xRot = Mth.clamp((float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())), -90f, 90f);
        return new Vec2(yRot, xRot);
    }

    /** Casts a ray from the camera through the crosshair and returns the first block or entity it hits. */
    private static Vec3 findCrosshairTarget(LocalPlayer player, Vec3 eye, Vec3 cameraPosition, Vec3 cameraForward) {
        // Start the ray level with the player, so blocks and mobs between the camera and the player are ignored
        double skip = Math.max(0, eye.subtract(cameraPosition).dot(cameraForward));
        Vec3 start = cameraPosition.add(cameraForward.scale(skip));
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
        return entityHit != null ? entityHit.getLocation() : end;
    }
}
