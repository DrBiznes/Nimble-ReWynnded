package com.jamino.nimblerewynnded;

import io.github.leawind.perspectiveapi.api.PerspectiveAPI;
import io.github.leawind.perspectiveapi.api.PerspectiveOverrideChain;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import com.jamino.nimblerewynnded.config.NimbleConfig;
import com.jamino.nimblerewynnded.perspective.ActionThirdPersonPerspective;
import com.jamino.nimblerewynnded.perspective.FreeThirdPersonPerspective;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.animal.equine.ZombieHorse;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.entity.monster.Strider;

public class NimbleRewynnded implements ClientModInitializer {
    public static final String MOD_ID = "nimblerewynnded";

    // Perspective API's built-in perspectives
    public static final String FIRST_PERSON = "perspective_api.first_person";
    public static final String THIRD_PERSON_BACK = "perspective_api.third_person_back";
    public static final String THIRD_PERSON_FRONT = "perspective_api.third_person_front";

    // priority:perspective_api.override
    /** Free or action third person, depending on the Third Person Mode setting. */
    private static final int CUSTOM_THIRD_PERSON_PRIORITY = 500;
    private static final int RIDING_PRIORITY = 1000;
    private static final int FRONT_VIEW_PRIORITY = 2000;
    private static final int CUTSCENE_PRIORITY = 3000;

    private static NimbleRewynnded instance;

    private KeyMapping frontViewKey;
    private KeyMapping swapShoulderKey;

    // Updated on client ticks, read by the override suppliers on render frames
    private boolean ridingThirdPerson;
    private boolean frontViewHeld;
    /** The perspective that replaces the toggle's behind view (free or action third person), or null for vanilla. */
    private volatile String customThirdPerson;
    private boolean inCutscene;
    private boolean wasRiding;

    @Override
    public void onInitializeClient() {
        instance = this;
        NimbleConfig.load();
        // Toggling uses vanilla's Toggle Perspective key, taken over in MinecraftMixin
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.parse("nimblerewynnded:keys"));
        frontViewKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.nimblerewynnded.frontview",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_LALT,
                category
        ));
        // Unbound by default
        swapShoulderKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.nimblerewynnded.swapshoulder",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                category
        ));

        // Each override temporarily replaces the perspective picked by the player's switcher.
        // When it returns null again, Perspective API falls back to whatever is below it,
        // so we never have to remember and restore the previous perspective ourselves.
        PerspectiveAPI.runWhenReady(MOD_ID, () -> {
            PerspectiveOverrideChain overrides = PerspectiveAPI.getOverrideChain();
            // With the free or action setting, the toggle's behind view becomes that camera.
            // While riding, both are unavailable, so this falls through to vanilla third person.
            overrides.register(CUSTOM_THIRD_PERSON_PRIORITY, () -> customThirdPerson);
            overrides.register(RIDING_PRIORITY, () -> ridingThirdPerson ? THIRD_PERSON_BACK : null);
            overrides.register(FRONT_VIEW_PRIORITY, () -> frontViewHeld ? THIRD_PERSON_FRONT : null);
            overrides.register(CUTSCENE_PRIORITY, () -> inCutscene ? FIRST_PERSON : null);
        });

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> NimbleSwitcher.selectOnFirstRun());
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void onClientTick(Minecraft client) {
        if (client.player == null || client.gameMode == null) {
            ridingThirdPerson = false;
            frontViewHeld = false;
            customThirdPerson = null;
            inCutscene = false;
            wasRiding = false;
            return;
        }

        boolean behindView = NimbleSwitcher.isSelected() && THIRD_PERSON_BACK.equals(NimbleSwitcher.selectedPerspective());
        customThirdPerson = behindView ? switch (NimbleConfig.get().thirdPersonMode) {
            case VANILLA -> null;
            case FREE -> FreeThirdPersonPerspective.ID;
            case ACTION -> ActionThirdPersonPerspective.ID;
        } : null;
        boolean riding = client.player.isPassenger();
        FreeThirdPersonPerspective.setAvailable(!riding);
        ActionThirdPersonPerspective.setAvailable(!riding);
        frontViewHeld = frontViewKey.isDown();
        while (swapShoulderKey.consumeClick()) {
            // Only while the action camera is showing, so a stray press elsewhere changes nothing
            if (PerspectiveAPI.isCurrent(ActionThirdPersonPerspective.ID)) {
                swapShoulder();
            }
        }
        // Wynncraft-specific cutscene handling
        // Wynncraft puts the player in spectator mode for cutscenes
        inCutscene = client.gameMode.getPlayerMode() == GameType.SPECTATOR;
        handleRidingPerspective(client);
    }

    /** Moves the action camera to the other shoulder and saves the choice. The camera slides across. */
    private static void swapShoulder() {
        NimbleConfig config = NimbleConfig.get();
        config.actionShoulder = config.actionShoulder == NimbleConfig.Shoulder.RIGHT
                ? NimbleConfig.Shoulder.LEFT
                : NimbleConfig.Shoulder.RIGHT;
        NimbleConfig.save();
    }

    /**
     * Called by MinecraftMixin for each press of vanilla's Toggle Perspective key while the
     * Nimble switcher is selected. Switches between first person and the behind view,
     * skipping the front view.
     */
    public static void onTogglePerspectivePressed() {
        if (instance != null) {
            instance.handlePerspectiveToggle();
        }
    }

    private void handlePerspectiveToggle() {
        // While the riding override is showing third person, toggle away from that
        // and keep the player's choice for the rest of the ride and after dismounting
        NimbleSwitcher.toggle(ridingThirdPerson ? THIRD_PERSON_BACK : null);
        ridingThirdPerson = false;
    }

    private void handleRidingPerspective(Minecraft client) {
        boolean isRiding = client.player.isPassenger();

        if (isRiding != wasRiding) {
            if (isRiding) {
                Entity vehicle = client.player.getVehicle();
                if (vehicle != null && !inCutscene && shouldChangePerspective(vehicle)) {
                    ridingThirdPerson = PerspectiveAPI.isCurrent(FIRST_PERSON)
                            || PerspectiveAPI.isCurrent(THIRD_PERSON_FRONT);
                }
            } else {
                ridingThirdPerson = false;
            }
            wasRiding = isRiding;
        }
    }

    //Add new entity classes here if wynncraft adds custom mounts
    private boolean shouldChangePerspective(Entity vehicle) {
        // Fallback for custom Wynncraft entities. On 1.21.11 these were matched by their intermediary class
        // names (class_1501 = Llama, class_1621 = Slime); Minecraft 26.x is unobfuscated, so match the classes.
        if (vehicle.getClass() == Llama.class || vehicle.getClass() == Slime.class) {
            return true;
        }

        return vehicle instanceof AbstractMinecart
                || vehicle instanceof Horse
                || vehicle instanceof SkeletonHorse
                || vehicle instanceof ZombieHorse
                || vehicle instanceof Camel
                || vehicle instanceof Boat
                || vehicle instanceof Strider
                || vehicle instanceof ArmorStand;
    }
}
