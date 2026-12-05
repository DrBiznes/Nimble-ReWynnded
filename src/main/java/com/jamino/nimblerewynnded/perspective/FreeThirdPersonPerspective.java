package com.jamino.nimblerewynnded.perspective;

import com.jamino.nimblerewynnded.config.NimbleConfig;
import com.jamino.nimblerewynnded.mixin.ClientInputAccessor;
import com.jamino.nimblerewynnded.mixin.KeyMappingAccessor;
import com.jamino.nimblerewynnded.mixin.LocalPlayerAccessor;
import io.github.leawind.perspectiveapi.api.PerspectiveAPI;
import io.github.leawind.perspectiveapi.api.PerspectiveBehavior;
import io.github.leawind.perspectiveapi.api.PerspectiveContext;
import io.github.leawind.perspectiveapi.api.PerspectiveInfo;
import io.github.leawind.perspectiveapi.api.PerspectiveMath;
import io.github.leawind.perspectiveapi.api.PerspectiveState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

/**
 * Free third person: the camera orbits the player and the mouse only turns the camera.
 * The player turns towards the direction they move in, and movement keys are relative to the camera.
 * Attacking or using an item turns the player to face whatever is under the crosshair, so
 * spells and attacks go where the camera aims. The scroll wheel zooms.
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
        traits = {"third_person", "controllable"})
public final class FreeThirdPersonPerspective implements PerspectiveBehavior {
    public static final String ID = "nimblerewynnded.free_third_person";

    /** Same factor vanilla uses to turn mouse movement into degrees. */
    private static final float MOUSE_ROTATION_SCALE = 0.15f;
    private static final float MAX_PITCH = 89.9f;
    private static final double ZOOM_SCROLL_BASE = 1.1487;
    private static final double ZOOM_HALFLIFE_MS = 100;
    /** Half-size of the box swept from the eyes to the camera, like vanilla's third person. */
    private static final double COLLISION_RADIUS = 0.1;
    private static final double AIM_RANGE = 64;

    private static FreeThirdPersonPerspective instance;
    private static volatile boolean available = true;

    // Camera orbit angles in Minecraft's convention (degrees)
    private float pitch;
    private float yaw;
    private boolean needInit = true;

    private double distance = NimbleConfig.MIN_DISTANCE;
    private double distanceTarget = NimbleConfig.MIN_DISTANCE;
    /** The distance setting last applied; zoom is kept between switches until the setting changes. */
    private double appliedDistanceSetting = Double.NaN;
    private long lastSmoothTime;

    /** Ticks left during which the player keeps facing the crosshair after an attack or use. */
    private int aimTicks;

    // The camera as last rendered, for aiming at the crosshair
    private Vec3 lastCameraPosition;
    private Vec3 lastCameraForward;
    /**
     * The rotation (x = yaw, y = pitch) that faces the crosshair, updated every frame on the client
     * thread. Read by clicks sent from other threads, which must not raycast the world themselves.
     */
    private volatile Vec2 crosshairRotation;
    private int crosshairRotationTick = -1;

    public FreeThirdPersonPerspective() {
        instance = this;
    }

    private static boolean active() {
        return instance != null && PerspectiveAPI.isCurrent(ID);
    }

    /** Updated on client ticks; free third person can't be used while riding. */
    public static void setAvailable(boolean value) {
        available = value;
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    // region input hooks (called from mixins)

    /** Returns true if the mouse movement was used to turn the camera instead of the player. */
    public static boolean onMouseTurn(double dx, double dy) {
        if (!active()) return false;
        instance.yaw += (float) dx * MOUSE_ROTATION_SCALE;
        instance.pitch = Mth.clamp(instance.pitch + (float) dy * MOUSE_ROTATION_SCALE, -MAX_PITCH, MAX_PITCH);
        return true;
    }

    /** Returns true if the scroll was used to zoom instead of changing the hotbar slot. */
    public static boolean onMouseScroll(double yOffset) {
        if (!active() || Minecraft.getInstance().isPaused() || !NimbleConfig.get().freeCameraScrollZoom) {
            return false;
        }
        instance.distanceTarget = Mth.clamp(instance.distanceTarget * Math.pow(ZOOM_SCROLL_BASE, -yOffset),
                NimbleConfig.MIN_DISTANCE, NimbleConfig.MAX_DISTANCE);
        return true;
    }

    /**
     * Called at the start of Minecraft#handleKeybinds, before clicks are sent to the server.
     * If the player is attacking or using an item, turns them to face the crosshair and tells the
     * server right away, because the regular rotation update is only sent later in the tick.
     */
    public static void beforeHandleKeybinds(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (!active() || player == null) return;
        if (!isPressed(minecraft.options.keyAttack) && !isPressed(minecraft.options.keyUse)) return;

        if (!instance.aimAndSendRotation(player)) return;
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
        if (!active() || player == null) return packet;

        float aimYaw;
        float aimPitch;
        if (minecraft.isSameThread()) {
            if (!instance.aimAndSendRotation(player)) return packet;
            aimYaw = player.getYRot();
            aimPitch = player.getXRot();
        } else {
            // Sent from another thread (Wynntils' spell caster): use the aim worked out on the client thread,
            // tell the server now, and turn the player on the client thread
            Vec2 aim = instance.crosshairRotation;
            if (aim == null) return packet;
            aimYaw = aim.x;
            aimPitch = aim.y;
            player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    aimYaw, aimPitch, player.onGround(), player.horizontalCollision));
            minecraft.execute(() -> instance.applyAim(player, aim.x, aim.y));
        }

        if (packet instanceof ServerboundUseItemPacket use
                && (use.getYRot() != aimYaw || use.getXRot() != aimPitch)) {
            return new ServerboundUseItemPacket(use.getHand(), use.getSequence(), aimYaw, aimPitch);
        }
        return packet;
    }

    /** Client thread: turns the player to a rotation the server has already been sent. */
    private void applyAim(LocalPlayer player, float aimYaw, float aimPitch) {
        if (!active() || Minecraft.getInstance().player != player) return;
        aimTicks = NimbleConfig.get().freeCameraAimTicks;
        setRotation(player, aimYaw, aimPitch);
        LocalPlayerAccessor accessor = (LocalPlayerAccessor) player;
        accessor.setYRotLast(aimYaw);
        accessor.setXRotLast(aimPitch);
    }

    /**
     * Turns the player to face the crosshair, keeps them facing it for the aim time, and tells the
     * server the new rotation right away, because the regular rotation update is only sent later in the tick.
     *
     * @return false if the camera hasn't been rendered yet
     */
    private boolean aimAndSendRotation(LocalPlayer player) {
        aimTicks = NimbleConfig.get().freeCameraAimTicks;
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

    /** Called right after the movement keys are read; makes them relative to the camera. */
    public static void onInputTick(LocalPlayer player, ClientInput input) {
        if (!active()) return;
        instance.remapMovement(player, input);
    }

    // endregion

    private void remapMovement(LocalPlayer player, ClientInput input) {
        boolean aiming = aimTicks > 0;
        if (aiming) {
            aimTicks--;
            faceCrosshair(player);
        }

        Vec2 move = input.getMoveVector(); // x = left, y = forward
        if (move.x == 0 && move.y == 0) return;

        // Movement direction in the world, relative to the camera
        float cameraYaw = yaw * Mth.DEG_TO_RAD;
        float worldX = move.x * Mth.cos(cameraYaw) - move.y * Mth.sin(cameraYaw);
        float worldZ = move.x * Mth.sin(cameraYaw) + move.y * Mth.cos(cameraYaw);

        if (!aiming) {
            // Turn towards the movement direction at a limited speed, and level out the head
            float turnSpeed = NimbleConfig.get().freeCameraTurnSpeed;
            float targetYaw = (float) Math.toDegrees(Math.atan2(-worldX, worldZ));
            player.setYRot(Mth.approachDegrees(player.getYRot(), targetYaw, turnSpeed));
            player.setXRot(Mth.approach(player.getXRot(), 0f, turnSpeed));
        }

        // Express the world direction relative to where the player now faces
        float playerYaw = player.getYRot() * Mth.DEG_TO_RAD;
        float left = worldX * Mth.cos(playerYaw) + worldZ * Mth.sin(playerYaw);
        float forward = -worldX * Mth.sin(playerYaw) + worldZ * Mth.cos(playerYaw);
        ((ClientInputAccessor) input).setMoveVector(new Vec2(left, forward));
    }

    /**
     * Turns the player to face whatever is under the crosshair.
     *
     * @return false if the camera hasn't been rendered yet
     */
    private boolean faceCrosshair(LocalPlayer player) {
        Vec2 aim = computeCrosshairRotation(player);
        if (aim == null) return false;
        crosshairRotation = aim;
        setRotation(player, aim.x, aim.y);
        return true;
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
    private Vec2 computeCrosshairRotation(LocalPlayer player) {
        if (lastCameraPosition == null) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 dir = findCrosshairTarget(player, eye).subtract(eye);
        if (dir.lengthSqr() < 1.0e-6) return null;
        float yRot = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float xRot = Mth.clamp((float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())), -90f, 90f);
        return new Vec2(yRot, xRot);
    }

    /** Casts a ray from the camera through the crosshair and returns the first block or entity it hits. */
    private Vec3 findCrosshairTarget(LocalPlayer player, Vec3 eye) {
        // Start the ray level with the player, so blocks and mobs between the camera and the player are ignored
        double skip = Math.max(0, eye.subtract(lastCameraPosition).dot(lastCameraForward));
        Vec3 start = lastCameraPosition.add(lastCameraForward.scale(skip));
        Vec3 end = start.add(lastCameraForward.scale(AIM_RANGE));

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

    // region camera

    @Override
    public void onActivate() {
        needInit = true;
        double setting = NimbleConfig.get().freeCameraDistance;
        if (setting != appliedDistanceSetting) {
            appliedDistanceSetting = setting;
            distanceTarget = setting;
        }
        distance = distanceTarget;
    }

    @Override
    public void computeCameraState(PerspectiveState.Mutable state, PerspectiveContext context) {
        Entity entity = context.cameraEntity();
        Vec3 eye = entity.getEyePosition(context.partialTicks());

        if (needInit) {
            // Start behind the player, looking where they look
            pitch = Mth.clamp(entity.getXRot(), -MAX_PITCH, MAX_PITCH);
            yaw = entity.getYRot();
            aimTicks = 0;
            needInit = false;
        }
        smoothZoom();

        Quaternionf rotation = PerspectiveMath.eulerDegToQuat(new Vector2f(pitch, yaw), new Quaternionf());
        Vector3f backward = PerspectiveMath.getBackward(rotation, new Vector3f());
        Vec3 back = new Vec3(backward.x, backward.y, backward.z);
        double clearDistance = clearDistance(entity.level(), entity, eye, back, distance);

        Vec3 position = eye.add(back.scale(clearDistance));
        state.position().set(position.x, position.y, position.z);
        state.rotation().set(rotation);
        // The FOV is left as vanilla computed it, so the player's FOV setting and effects apply
    }

    @Override
    public void afterCameraStateResolved(PerspectiveState state, PerspectiveContext context) {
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

    @Override
    public void onDeactivate() {
        crosshairRotation = null;
        crosshairRotationTick = -1;
    }

    /** How far the camera can go from the eyes before hitting a block, like vanilla's third person. */
    private static double clearDistance(Level level, Entity entity, Vec3 eye, Vec3 back, double maxDistance) {
        double result = maxDistance;
        for (int i = 0; i < 8; i++) {
            Vec3 offset = new Vec3(
                    ((i & 1) * 2 - 1) * COLLISION_RADIUS,
                    ((i >> 1 & 1) * 2 - 1) * COLLISION_RADIUS,
                    ((i >> 2 & 1) * 2 - 1) * COLLISION_RADIUS);
            Vec3 from = eye.add(offset);
            Vec3 to = from.add(back.scale(maxDistance));
            HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS) {
                result = Math.min(result, hit.getLocation().distanceTo(from));
            }
        }
        return result;
    }

    private void smoothZoom() {
        long now = System.currentTimeMillis();
        double decay = Math.pow(0.5, (now - lastSmoothTime) / ZOOM_HALFLIFE_MS);
        distance += (distanceTarget - distance) * (1 - decay);
        lastSmoothTime = now;
    }

    // endregion
}
