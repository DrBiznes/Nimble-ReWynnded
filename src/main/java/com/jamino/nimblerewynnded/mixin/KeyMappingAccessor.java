package com.jamino.nimblerewynnded.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    /** Presses not yet handled; a quick tap can be released before the tick handles it. */
    @Accessor("clickCount")
    int getClickCount();
}
