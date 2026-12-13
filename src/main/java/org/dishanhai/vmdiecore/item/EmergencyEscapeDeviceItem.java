package org.dishanhai.vmdiecore.item;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.dishanhai.vmdiecore.map.BaseAnchor;

/** 紧急逃脱装置：使用后消耗，把玩家送回最后的基地方块。 */
public class EmergencyEscapeDeviceItem extends Item {

    public EmergencyEscapeDeviceItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.sidedSuccess(stack, true);
        }
        if (serverPlayer.isPassenger()) {
            serverPlayer.stopRiding();
        }
        BaseAnchor.teleportHome(serverPlayer);
        serverPlayer.displayClientMessage(Component.translatable("message.vmdiecore.escape.used"), true);
        stack.consume(1, player);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
