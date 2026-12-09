package org.dishanhai.vmdiecore.monster;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;

/**
 * Race spellbooks behave like enchanted books in an anvil and nowhere else.
 *
 * NeoForge fires {@link AnvilUpdateEvent} from {@code AnvilMenu.createResult}, and a non-empty
 * output replaces the vanilla result entirely. The merge rules below mirror the vanilla book
 * branch (level bump on a duplicate, anvil cost halved as for books, name handling, repair cost).
 */
public final class AnvilBookEvents {
    @SubscribeEvent public void anvil(AnvilUpdateEvent e){
        ItemStack right=e.getRight();
        if(!(right.getItem() instanceof RaceBook book))return;
        ItemStack left=e.getLeft();
        if(left.isEmpty() || !EnchantmentHelper.canStoreEnchantments(left))return;
        var registryAccess=e.getPlayer().level().registryAccess();
        var holder=book.enchantment(registryAccess);
        Enchantment enchantment=holder.value();
        ItemEnchantments existing=EnchantmentHelper.getEnchantmentsForCrafting(left);
        int previous=existing.getLevel(holder);
        int target=previous==book.level()?book.level()+1:Math.max(book.level(),previous);
        target=Math.min(target,enchantment.getMaxLevel());
        if(target<=previous)return;
        boolean creative=e.getPlayer().getAbilities().instabuild;
        if(!creative && !left.supportsEnchantment(holder))return;
        for(var entry:existing.keySet())if(!entry.equals(holder) && !Enchantment.areCompatible(entry,holder))return;
        if(!left.isBookEnchantable(right))return;

        ItemStack output=left.copy();
        ItemEnchantments.Mutable mutable=new ItemEnchantments.Mutable(existing);
        mutable.set(holder,target);
        EnchantmentHelper.setEnchantments(output,mutable.toImmutable());

        String name=e.getName();
        int renameCost=0;
        if(name!=null && !name.isBlank()){
            if(!name.equals(left.getHoverName().getString())){
                renameCost=1;
                output.set(DataComponents.CUSTOM_NAME,Component.literal(name));
            }
        }else if(left.has(DataComponents.CUSTOM_NAME)){
            renameCost=1;
            output.remove(DataComponents.CUSTOM_NAME);
        }

        int leftRepair=left.getOrDefault(DataComponents.REPAIR_COST,Integer.valueOf(0));
        int rightRepair=right.getOrDefault(DataComponents.REPAIR_COST,Integer.valueOf(0));
        int step=Math.max(1,enchantment.getAnvilCost()/2);
        long cost=(long)leftRepair+(long)rightRepair+(long)step*target+renameCost;
        if(cost>=40 && !creative)return;
        if(renameCost==0)output.set(DataComponents.REPAIR_COST,AnvilMenu.calculateIncreasedRepairCost(Math.max(leftRepair,rightRepair)));

        e.setOutput(output);
        e.setCost(cost);
        e.setMaterialCost(1);
    }
}
