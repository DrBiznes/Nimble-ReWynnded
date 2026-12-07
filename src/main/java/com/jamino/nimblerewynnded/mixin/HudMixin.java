package com.jamino.nimblerewynnded.mixin;

import com.jamino.nimblerewynnded.perspective.ActionThirdPersonPerspective;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Hud.class)
public class HudMixin {
    /**
     * Vanilla only draws the crosshair in first person. In the action camera it is drawn too, so the
     * player can see where they aim.
     * <p>
     * Wynntils posts its crosshair render event at the start of this method, before this check, so its
     * crosshair features (such as hiding it in cutscenes) still apply.
     */
    @ModifyExpressionValue(method = "extractCrosshair(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
    private boolean nimble$showCrosshairInActionCamera(boolean firstPerson) {
        return firstPerson || ActionThirdPersonPerspective.showsCrosshair();
    }
}
