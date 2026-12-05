package com.jamino.nimblerewynnded.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The rotation last sent to the server, so vanilla doesn't resend one we already sent. */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    @Accessor("yRotLast")
    float getYRotLast();

    @Accessor("yRotLast")
    void setYRotLast(float value);

    @Accessor("xRotLast")
    float getXRotLast();

    @Accessor("xRotLast")
    void setXRotLast(float value);
}
