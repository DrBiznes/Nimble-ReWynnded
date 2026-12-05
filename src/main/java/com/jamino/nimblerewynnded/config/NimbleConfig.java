package com.jamino.nimblerewynnded.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.jamino.nimblerewynnded.NimbleRewynnded;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Nimble's settings, stored as JSON in {@code config/nimblerewynnded.json}.
 * <p>
 * Managed with Gson (bundled with Minecraft), so no config library is required.
 * The optional settings screen (Mod Menu + Cloth Config) edits {@link #get()} and calls {@link #save()}.
 */
public final class NimbleConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(NimbleConfig.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve(NimbleRewynnded.MOD_ID + ".json");

    public static final double MIN_DISTANCE = 1.5;
    /** Kept close to vanilla's 4 blocks: Wynncraft only allows "limited" camera displacement. */
    public static final double MAX_DISTANCE = 6.0;
    public static final float MIN_TURN_SPEED = 5f;
    public static final float MAX_TURN_SPEED = 180f;
    public static final int MIN_AIM_TICKS = 0;
    public static final int MAX_AIM_TICKS = 100;
    public static final float MIN_COMBAT_SECONDS = 0.5f;
    public static final float MAX_COMBAT_SECONDS = 30f;
    public static final double MAX_SHOULDER_OFFSET = 1.5;
    public static final double MIN_HEIGHT_OFFSET = -0.5;
    public static final double MAX_HEIGHT_OFFSET = 1.0;
    public static final int MAX_VERTICAL_SMOOTHING_MS = 200;

    /** Which side of the player the action camera sits on. */
    public enum Shoulder {
        LEFT,
        RIGHT
    }

    /** Which camera the behind view of the perspective toggle uses. */
    public enum ThirdPersonMode {
        /** Vanilla third person behind the player. */
        VANILLA,
        /** The camera orbits the player; the player runs in the direction they move. */
        FREE,
        /** Action camera: the player always faces the crosshair and strafes. */
        ACTION
    }

    private static NimbleConfig instance = new NimbleConfig();

    // Defaults. Field names are the JSON keys, so renaming one resets it for existing players.
    public ThirdPersonMode thirdPersonMode = ThirdPersonMode.VANILLA;
    /** Free third person: camera distance in blocks. */
    public double freeCameraDistance = 4.0;
    /** Free third person: how fast the player turns to face the way they move, in degrees per tick. */
    public float freeCameraTurnSpeed = 30f;
    /** Free third person: how long the player keeps facing the crosshair after attacking or using an item, in ticks. */
    public int freeCameraAimTicks = 20;
    /** Action camera: camera distance in blocks. */
    public double actionDistance = 4.0;
    /** Action camera: which shoulder the camera looks over; the Swap Shoulder key changes it. */
    public Shoulder actionShoulder = Shoulder.RIGHT;
    /** Action camera: how far to the side of the player the camera sits, in blocks. */
    public double actionShoulderOffset = 0.75;
    /** Action camera: how far above eye level the camera sits, in blocks (negative is below). */
    public double actionHeightOffset = 0.2;
    /**
     * Action camera: how softly the camera follows the player up and down (jumps, landings, steps), as the
     * time in milliseconds to close half the gap. 0 = off, the camera height follows the player exactly.
     */
    public int actionVerticalSmoothingMs = 0;
    /** Action camera: draw the crosshair. */
    public boolean actionShowCrosshair = true;
    /** Action camera: don't draw the player while a wall has pushed the camera into their head. */
    public boolean actionHidePlayerWhenClose = true;
    /** Action camera: face the way you move when not fighting, instead of always facing the crosshair. */
    public boolean actionRelaxedExploring = true;
    /** Action camera: how long after the last attack or use the player keeps facing the crosshair, in seconds. */
    public float actionCombatSeconds = 5f;
    /** Action camera: how fast the player turns to face the way they move while exploring, in degrees per tick. */
    public float actionTurnSpeed = 30f;

    public static NimbleConfig get() {
        return instance;
    }

    /** Loads the config file, creating it with the defaults if it doesn't exist yet. */
    public static void load() {
        if (Files.exists(PATH)) {
            try (Reader reader = Files.newBufferedReader(PATH, StandardCharsets.UTF_8)) {
                NimbleConfig loaded = GSON.fromJson(reader, NimbleConfig.class);
                if (loaded != null) {
                    instance = loaded;
                }
            } catch (IOException | JsonParseException e) {
                LOGGER.warn("Could not read {}, using the default settings", PATH, e);
                instance = new NimbleConfig();
            }
        }
        instance.sanitize();
        save();
    }

    public static void save() {
        instance.sanitize();
        try {
            Files.createDirectories(PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(PATH, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", PATH, e);
        }
    }

    /** Puts missing or out-of-range values (e.g. from a hand-edited file) back into range. */
    private void sanitize() {
        if (thirdPersonMode == null) thirdPersonMode = ThirdPersonMode.VANILLA;
        if (!Double.isFinite(freeCameraDistance)) freeCameraDistance = 4.0;
        freeCameraDistance = Mth.clamp(freeCameraDistance, MIN_DISTANCE, MAX_DISTANCE);
        if (!Float.isFinite(freeCameraTurnSpeed)) freeCameraTurnSpeed = 30f;
        freeCameraTurnSpeed = Mth.clamp(freeCameraTurnSpeed, MIN_TURN_SPEED, MAX_TURN_SPEED);
        freeCameraAimTicks = Mth.clamp(freeCameraAimTicks, MIN_AIM_TICKS, MAX_AIM_TICKS);
        if (!Double.isFinite(actionDistance)) actionDistance = 4.0;
        actionDistance = Mth.clamp(actionDistance, MIN_DISTANCE, MAX_DISTANCE);
        if (actionShoulder == null) actionShoulder = Shoulder.RIGHT;
        if (!Double.isFinite(actionShoulderOffset)) actionShoulderOffset = 0.75;
        actionShoulderOffset = Mth.clamp(actionShoulderOffset, 0, MAX_SHOULDER_OFFSET);
        if (!Double.isFinite(actionHeightOffset)) actionHeightOffset = 0.2;
        actionHeightOffset = Mth.clamp(actionHeightOffset, MIN_HEIGHT_OFFSET, MAX_HEIGHT_OFFSET);
        actionVerticalSmoothingMs = Mth.clamp(actionVerticalSmoothingMs, 0, MAX_VERTICAL_SMOOTHING_MS);
        if (!Float.isFinite(actionCombatSeconds)) actionCombatSeconds = 5f;
        actionCombatSeconds = Mth.clamp(actionCombatSeconds, MIN_COMBAT_SECONDS, MAX_COMBAT_SECONDS);
        if (!Float.isFinite(actionTurnSpeed)) actionTurnSpeed = 30f;
        actionTurnSpeed = Mth.clamp(actionTurnSpeed, MIN_TURN_SPEED, MAX_TURN_SPEED);
    }
}
