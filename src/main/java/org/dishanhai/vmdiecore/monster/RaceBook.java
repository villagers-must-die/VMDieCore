package org.dishanhai.vmdiecore.monster;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * A stackable spellbook bound to one weave. It is deliberately not an
 * {@code Items.ENCHANTED_BOOK}: crafting ignores it, and only the anvil path
 * ({@link AnvilBookEvents}) turns it into an actual enchantment.
 */
public final class RaceBook extends Item {
    public final int weave;

    public RaceBook(Properties properties,int weave){super(properties);this.weave=weave;}

    public String enchantId(){return MonsterPerspective.ENCHANTS[weave];}
    public int level(){return MonsterPerspective.LEVELS[weave];}
    public boolean curse(){return enchantId().endsWith("_curse");}

    public net.minecraft.core.Holder<Enchantment> enchantment(HolderLookup.Provider registries){
        return registries.lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(ResourceKey.create(Registries.ENCHANTMENT,ResourceLocation.withDefaultNamespace(enchantId())));
    }
}
