package com.jamino.nimblerewynnded.config;

import com.jamino.nimblerewynnded.config.NimbleConfig.ThirdPersonMode;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Settings screen built with Cloth Config.
 * <p>
 * Only loaded when Cloth Config is installed: nothing else may reference this class,
 * except {@link ModMenuIntegration} after checking that Cloth Config is present.
 */
final class ClothConfigScreen {
    private static final String KEY = "config.nimblerewynnded.";

    private ClothConfigScreen() {
    }

    static Screen create(Screen parent) {
        NimbleConfig config = NimbleConfig.get();
        NimbleConfig defaults = new NimbleConfig();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable(KEY + "title"))
                .setSavingRunnable(NimbleConfig::save);
        ConfigEntryBuilder entries = builder.entryBuilder();

        ConfigCategory camera = builder.getOrCreateCategory(Component.translatable(KEY + "category.camera"));
        camera.addEntry(entries.startEnumSelector(
                        Component.translatable(KEY + "thirdPersonMode"), ThirdPersonMode.class, config.thirdPersonMode)
                .setDefaultValue(defaults.thirdPersonMode)
                .setEnumNameProvider(mode -> Component.translatable(
                        KEY + "thirdPersonMode." + mode.name().toLowerCase(Locale.ROOT)))
                .setTooltip(Component.translatable(KEY + "thirdPersonMode.tooltip"))
                .setSaveConsumer(value -> config.thirdPersonMode = value)
                .build());

        ConfigCategory free = builder.getOrCreateCategory(Component.translatable(KEY + "category.free"));
        free.addEntry(entries.startDoubleField(
                        Component.translatable(KEY + "freeCameraDistance"), config.freeCameraDistance)
                .setDefaultValue(defaults.freeCameraDistance)
                .setMin(NimbleConfig.MIN_DISTANCE)
                .setMax(NimbleConfig.MAX_DISTANCE)
                .setTooltip(Component.translatable(KEY + "freeCameraDistance.tooltip"))
                .setSaveConsumer(value -> config.freeCameraDistance = value)
                .build());
        free.addEntry(entries.startFloatField(
                        Component.translatable(KEY + "freeCameraTurnSpeed"), config.freeCameraTurnSpeed)
                .setDefaultValue(defaults.freeCameraTurnSpeed)
                .setMin(NimbleConfig.MIN_TURN_SPEED)
                .setMax(NimbleConfig.MAX_TURN_SPEED)
                .setTooltip(Component.translatable(KEY + "freeCameraTurnSpeed.tooltip"))
                .setSaveConsumer(value -> config.freeCameraTurnSpeed = value)
                .build());
        free.addEntry(entries.startIntSlider(
                        Component.translatable(KEY + "freeCameraAimTicks"), config.freeCameraAimTicks,
                        NimbleConfig.MIN_AIM_TICKS, NimbleConfig.MAX_AIM_TICKS)
                .setDefaultValue(defaults.freeCameraAimTicks)
                .setTextGetter(ticks -> Component.translatable(KEY + "freeCameraAimTicks.value",
                        String.format(Locale.ROOT, "%.2f", ticks / 20.0)))
                .setTooltip(Component.translatable(KEY + "freeCameraAimTicks.tooltip"))
                .setSaveConsumer(value -> config.freeCameraAimTicks = value)
                .build());

        ConfigCategory action = builder.getOrCreateCategory(Component.translatable(KEY + "category.action"));
        action.addEntry(entries.startDoubleField(
                        Component.translatable(KEY + "actionDistance"), config.actionDistance)
                .setDefaultValue(defaults.actionDistance)
                .setMin(NimbleConfig.MIN_DISTANCE)
                .setMax(NimbleConfig.MAX_DISTANCE)
                .setTooltip(Component.translatable(KEY + "actionDistance.tooltip"))
                .setSaveConsumer(value -> config.actionDistance = value)
                .build());
        action.addEntry(entries.startEnumSelector(
                        Component.translatable(KEY + "actionShoulder"), NimbleConfig.Shoulder.class, config.actionShoulder)
                .setDefaultValue(defaults.actionShoulder)
                .setEnumNameProvider(shoulder -> Component.translatable(
                        KEY + "actionShoulder." + shoulder.name().toLowerCase(Locale.ROOT)))
                .setTooltip(Component.translatable(KEY + "actionShoulder.tooltip"))
                .setSaveConsumer(value -> config.actionShoulder = value)
                .build());
        action.addEntry(entries.startDoubleField(
                        Component.translatable(KEY + "actionShoulderOffset"), config.actionShoulderOffset)
                .setDefaultValue(defaults.actionShoulderOffset)
                .setMin(0)
                .setMax(NimbleConfig.MAX_SHOULDER_OFFSET)
                .setTooltip(Component.translatable(KEY + "actionShoulderOffset.tooltip"))
                .setSaveConsumer(value -> config.actionShoulderOffset = value)
                .build());
        action.addEntry(entries.startDoubleField(
                        Component.translatable(KEY + "actionHeightOffset"), config.actionHeightOffset)
                .setDefaultValue(defaults.actionHeightOffset)
                .setMin(NimbleConfig.MIN_HEIGHT_OFFSET)
                .setMax(NimbleConfig.MAX_HEIGHT_OFFSET)
                .setTooltip(Component.translatable(KEY + "actionHeightOffset.tooltip"))
                .setSaveConsumer(value -> config.actionHeightOffset = value)
                .build());
        action.addEntry(entries.startIntSlider(
                        Component.translatable(KEY + "actionVerticalSmoothingMs"), config.actionVerticalSmoothingMs,
                        0, NimbleConfig.MAX_VERTICAL_SMOOTHING_MS)
                .setDefaultValue(defaults.actionVerticalSmoothingMs)
                .setTextGetter(ms -> ms == 0
                        ? Component.translatable(KEY + "actionVerticalSmoothingMs.off")
                        : Component.translatable(KEY + "actionVerticalSmoothingMs.value", ms))
                .setTooltip(Component.translatable(KEY + "actionVerticalSmoothingMs.tooltip"))
                .setSaveConsumer(value -> config.actionVerticalSmoothingMs = value)
                .build());
        action.addEntry(entries.startBooleanToggle(
                        Component.translatable(KEY + "actionShowCrosshair"), config.actionShowCrosshair)
                .setDefaultValue(defaults.actionShowCrosshair)
                .setTooltip(Component.translatable(KEY + "actionShowCrosshair.tooltip"))
                .setSaveConsumer(value -> config.actionShowCrosshair = value)
                .build());
        action.addEntry(entries.startBooleanToggle(
                        Component.translatable(KEY + "actionHidePlayerWhenClose"), config.actionHidePlayerWhenClose)
                .setDefaultValue(defaults.actionHidePlayerWhenClose)
                .setTooltip(Component.translatable(KEY + "actionHidePlayerWhenClose.tooltip"))
                .setSaveConsumer(value -> config.actionHidePlayerWhenClose = value)
                .build());
        action.addEntry(entries.startBooleanToggle(
                        Component.translatable(KEY + "actionRelaxedExploring"), config.actionRelaxedExploring)
                .setDefaultValue(defaults.actionRelaxedExploring)
                .setTooltip(Component.translatable(KEY + "actionRelaxedExploring.tooltip"))
                .setSaveConsumer(value -> config.actionRelaxedExploring = value)
                .build());
        action.addEntry(entries.startFloatField(
                        Component.translatable(KEY + "actionCombatSeconds"), config.actionCombatSeconds)
                .setDefaultValue(defaults.actionCombatSeconds)
                .setMin(NimbleConfig.MIN_COMBAT_SECONDS)
                .setMax(NimbleConfig.MAX_COMBAT_SECONDS)
                .setTooltip(Component.translatable(KEY + "actionCombatSeconds.tooltip"))
                .setSaveConsumer(value -> config.actionCombatSeconds = value)
                .build());
        action.addEntry(entries.startFloatField(
                        Component.translatable(KEY + "actionTurnSpeed"), config.actionTurnSpeed)
                .setDefaultValue(defaults.actionTurnSpeed)
                .setMin(NimbleConfig.MIN_TURN_SPEED)
                .setMax(NimbleConfig.MAX_TURN_SPEED)
                .setTooltip(Component.translatable(KEY + "actionTurnSpeed.tooltip"))
                .setSaveConsumer(value -> config.actionTurnSpeed = value)
                .build());

        return builder.build();
    }
}
