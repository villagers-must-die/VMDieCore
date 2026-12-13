package org.dishanhai.vmdiecore.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.dishanhai.vmdiecore.map.BaseAnchor;

/**
 * 基地方块：记录玩家回程坐标。多个玩家可以各自记录同一个方块。
 * 潜行右键时记录该玩家「最后一个交互过的基地方块」。
 */
public class BasementBlock extends Block {

    public BasementBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                BaseAnchor.remember(player, level.dimension(), pos);
                player.displayClientMessage(Component.translatable("message.vmdiecore.basement.saved",
                        pos.getX(), pos.getY(), pos.getZ()), true);
            } else {
                player.displayClientMessage(Component.translatable("message.vmdiecore.basement.hint"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
