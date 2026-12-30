package org.dishanhai.vmdiecore.map;

import net.minecraft.nbt.CompoundTag;

import java.util.Objects;

/** 点位三元组：分组 A、分组 B、标签。用于导出索引与运行期检索。 */
public record WaypointKey(int groupA, int groupB, String tag) {

    public WaypointKey {
        tag = Objects.requireNonNullElse(tag, "");
    }

    public static WaypointKey of(int groupA, int groupB, String tag) {
        return new WaypointKey(groupA, groupB, tag);
    }

    public String display() {
        return groupA + "-" + groupB + "-" + tag;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("a", groupA);
        tag.putInt("b", groupB);
        tag.putString("tag", this.tag);
        return tag;
    }

    public static WaypointKey load(CompoundTag tag) {
        return new WaypointKey(tag.getInt("a"), tag.getInt("b"), tag.getString("tag"));
    }

    /** 校验：A、B 必须为正整数，标签非空且只含字母数字下划线短横。 */
    public boolean valid() {
        return groupA > 0 && groupB > 0 && !tag.isEmpty() && tag.matches("[A-Za-z0-9_-]{1,16}");
    }
}
