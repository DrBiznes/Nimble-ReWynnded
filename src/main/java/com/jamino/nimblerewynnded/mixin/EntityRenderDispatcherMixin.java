package com.jamino.nimblerewynnded.mixin;

import com.jamino.nimblerewynnded.perspective.ActionThirdPersonPerspective;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    /** In the action camera, the player isn't drawn while a wall has pushed the camera into their head. */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void nimble$hidePlayerWhenCameraIsClose(Entity entity, Frustum frustum, double x, double y, double z, float partialTicks,
                                                    CallbackInfoReturnable<Boolean> cir) {
        if (ActionThirdPersonPerspective.hidesEntity(entity)) {
            cir.setReturnValue(false);
        }
    }
}
