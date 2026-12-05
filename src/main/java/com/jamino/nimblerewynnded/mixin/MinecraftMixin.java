package com.jamino.nimblerewynnded.mixin;

import com.jamino.nimblerewynnded.NimbleRewynnded;
import com.jamino.nimblerewynnded.NimbleSwitcher;
import com.jamino.nimblerewynnded.perspective.FreeThirdPersonPerspective;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    /**
     * Takes over vanilla's Toggle Perspective key before vanilla's handleKeybinds loop sees it.
     * Each press is a Nimble toggle (first person / behind view, never the front view),
     * so vanilla never cycles through THIRD_PERSON_FRONT.
     * <p>
     * Only applies while the Nimble switcher is the one selected in Perspective API;
     * any other switcher consumes the vanilla key itself.
     */
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void nimble$handleTogglePerspective(CallbackInfo ci) {
        if (!NimbleSwitcher.isSelected()) return;
        Minecraft mc = (Minecraft) (Object) this;
        while (mc.options.keyTogglePerspective.consumeClick()) {
            NimbleRewynnded.onTogglePerspectivePressed();
        }
    }

    /** In free third person, turns the player towards the crosshair before attacks and item uses are sent. */
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void nimble$aimAtCrosshair(CallbackInfo ci) {
        FreeThirdPersonPerspective.beforeHandleKeybinds((Minecraft) (Object) this);
    }
}
