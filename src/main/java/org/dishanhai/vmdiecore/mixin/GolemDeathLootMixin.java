package org.dishanhai.vmdiecore.mixin;

import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * ModularGolems refunds one crafting ingredient per part material when a golem dies
 * ({@code drop.forEach(...)} in {@code dropCustomDeathLoot}). That refund is removed here while
 * the rest of the method, weapon and equipment drops included, is left untouched.
 */
@Mixin(targets="dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity",remap=false)
public abstract class GolemDeathLootMixin {
    @Redirect(method="dropCustomDeathLoot",
            at=@At(value="INVOKE",target="Ljava/util/Map;forEach(Ljava/util/function/BiConsumer;)V"))
    private void vmdiecore$skipMaterialRefund(Map<Item,Integer> drops,BiConsumer<Item,Integer> action){
        // Intentionally drop nothing: golems no longer refund their part materials.
    }
}
