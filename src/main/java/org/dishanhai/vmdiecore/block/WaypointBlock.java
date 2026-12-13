package org.dishanhai.vmdiecore.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** 点位方块：不可破坏，仅创造模式可改数据。 */
public class WaypointBlock extends Block implements EntityBlock {

    public WaypointBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WaypointBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof WaypointBlockEntity waypoint) {
            if (player.isCreative()) {
                player.displayClientMessage(Component.translatable("message.vmdiecore.waypoint.current",
                        waypoint.key().display()), true);
            } else {
                player.displayClientMessage(Component.translatable("message.vmdiecore.waypoint.readonly"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
