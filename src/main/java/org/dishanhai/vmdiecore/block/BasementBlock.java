package org.dishanhai.vmdiecore.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.dishanhai.vmdiecore.map.BaseAnchor;
import org.dishanhai.vmdiecore.map.MapService;

/**
 * 基地方块：不需要任何配置。潜行右键即「传送」：
 * 记录该方块为本玩家回程锚点，并尝试进入当前地图维度。
 */
public class BasementBlock extends Block {

    public BasementBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown()) {
                BaseAnchor.remember(player, level.dimension(), pos);
                if (!MapService.tryEnter(serverPlayer)) {
                    player.displayClientMessage(Component.translatable("message.vmdiecore.basement.no_map"), true);
                }
            } else {
                player.displayClientMessage(Component.translatable("message.vmdiecore.basement.hint"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
