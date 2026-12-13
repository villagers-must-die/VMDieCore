package org.dishanhai.vmdiecore.block;

import net.minecraft.world.level.block.Block;

/**
 * 中转方块：标记玩家进入地图维度时的落点。地图导出时只保留一个，
 * 未被保留的方块在加载后不参与任何判定。
 */
public class TransferBlock extends Block {

    public TransferBlock(Properties properties) {
        super(properties);
    }
}
