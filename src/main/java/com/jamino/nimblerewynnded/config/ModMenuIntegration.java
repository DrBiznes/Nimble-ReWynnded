package com.jamino.nimblerewynnded.config;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Mod Menu entrypoint; only loaded when Mod Menu is installed.
 * The settings screen also needs Cloth Config; without it Mod Menu shows no config button
 * and the settings can still be edited in {@code config/nimblerewynnded.json}.
 */
public final class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isModLoaded("cloth-config") || loader.isModLoaded("cloth-config2")) {
            return ClothConfigScreen::create;
        }
        return ModMenuApi.super.getModConfigScreenFactory();
    }
}
