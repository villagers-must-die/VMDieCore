package org.dishanhai.vmdiecore.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.dishanhai.vmdiecore.map.WaypointKey;
import org.dishanhai.vmdiecore.registry.VMDRegistries;

/** 存点位三元组的方块实体。 */
public class WaypointBlockEntity extends BlockEntity {
    private int groupA = 1;
    private int groupB = 1;
    private String tag = "a";

    public WaypointBlockEntity(BlockPos pos, BlockState state) {
        super(VMDRegistries.VISIT_POINT_BE.get(), pos, state);
    }

    public WaypointKey key() {
        return new WaypointKey(groupA, groupB, tag);
    }

    public void setKey(WaypointKey key) {
        this.groupA = key.groupA();
        this.groupB = key.groupB();
        this.tag = key.tag();
        setChanged();
    }

    public String tagValue() {
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("group_a", groupA);
        tag.putInt("group_b", groupB);
        tag.putString("point_tag", this.tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        groupA = tag.getInt("group_a");
        groupB = tag.getInt("group_b");
        this.tag = tag.getString("point_tag");
    }
}
