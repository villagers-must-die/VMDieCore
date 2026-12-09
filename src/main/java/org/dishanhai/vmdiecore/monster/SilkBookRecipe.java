package org.dishanhai.vmdiecore.monster;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.Level;

/**
 * One woven cloth plus four separate books converts into four enchanted books.
 *
 * This cannot be a JSON shapeless recipe: the item codec rejects a result stack of four
 * on the non-stackable enchanted book ("Item stack with stack size of 4 was larger than
 * maximum: 1"), so the whole recipe set fails to load. Building the stack in code sidesteps
 * that check while keeping the four-in four-out economy.
 */
public final class SilkBookRecipe extends CustomRecipe {
    private static final int[] LEVELS={2,2,1,3,3,4,3,3,1,1};

    public SilkBookRecipe(CraftingBookCategory category){super(category);}

    /** Weave index when the grid is exactly one cloth plus four single books, else -1. */
    private static int weaveOf(CraftingInput input){
        int fabric=-1;int books=0;
        for(int i=0;i<input.size();i++){
            ItemStack stack=input.getItem(i);if(stack.isEmpty())continue;
            int weave=SilkRecipe.weave(stack);
            if(weave>=0){if(fabric>=0)return -1;fabric=weave;continue;}
            // Separate slots of one book each: the crafting menu consumes one item per slot.
            if(stack.is(Items.BOOK) && stack.getCount()==1){books++;continue;}
            return -1;
        }
        return fabric>=0 && books==4 ? fabric : -1;
    }

    private ItemStack result(CraftingInput input,HolderLookup.Provider registries){
        int fabric=weaveOf(input);
        if(fabric<0)return ItemStack.EMPTY;
        var enchant=registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(
                ResourceKey.create(Registries.ENCHANTMENT,ResourceLocation.withDefaultNamespace(MonsterPerspective.ENCHANTS[fabric])));
        ItemEnchantments.Mutable mutable=new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        mutable.set(enchant,LEVELS[fabric]);
        ItemStack books=new ItemStack(Items.ENCHANTED_BOOK,4);
        books.set(DataComponents.STORED_ENCHANTMENTS,mutable.toImmutable());
        return books;
    }

    @Override public boolean matches(CraftingInput input,Level level){return !result(input,level.registryAccess()).isEmpty();}
    @Override public ItemStack assemble(CraftingInput input,HolderLookup.Provider registries){return result(input,registries);}
    @Override public boolean canCraftInDimensions(int width,int height){return width*height>=5;}
    @Override public RecipeSerializer<?> getSerializer(){return MonsterPerspective.SILK_BOOK.get();}
}
