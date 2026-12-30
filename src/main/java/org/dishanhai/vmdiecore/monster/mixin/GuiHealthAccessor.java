package org.dishanhai.vmdiecore.monster.mixin;

import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 1.21.1 Gui heart-bar animation cache. Reset once after a Vesperis bat-form health-cap change so
 * the old display health and hurt/heal blink timers do not leak into the new form.
 */
@Mixin(Gui.class)
public interface GuiHealthAccessor {
    @Accessor("lastHealth")
    void mp$setLastHealth(int value);

    @Accessor("displayHealth")
    void mp$setDisplayHealth(int value);

    @Accessor("lastHealthTime")
    void mp$setLastHealthTime(long value);

    @Accessor("healthBlinkTime")
    void mp$setHealthBlinkTime(long value);
}
