package org.dishanhai.vmdiecore.day;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.world.DungeonLevel;

/**
 * 白昼/黑夜长短调节。只作用于 vmd 命名空间下拥有昼夜循环的维度（vmdiecore:origin），
 * 地牢与地图维度时间已冻结，不受影响。
 *
 * dayTime 周期固定 24000：0~12000 为白昼（日出到日落），12000~24000 为黑夜。
 * 输入 r 为白昼占一天真实时长的比例：白昼 = 24000*r 真实 tick，黑夜 = 24000*(1-r)。
 * 天体轨迹仍由 dayTime mod 24000 决定，因此只改变运行速度，一天总时长恒为 24000 tick。
 */
public final class DayCycle {
    public static final double DEFAULT_RATIO = 0.5;
    private static final long FULL_DAY = 24000L;
    private static final long DAY_LENGTH = 12000L;
    private static final String DATA_NAME = "vmdiecore_day";

    private static double ratio = DEFAULT_RATIO;

    public static double ratio() {
        return ratio;
    }

    /** 指定 dayTime 下每 tick 应推进的 dayTime 量。 */
    public static double rateAt(long dayTime, double ratio) {
        long time = Math.floorMod(dayTime, FULL_DAY);
        return time < DAY_LENGTH ? 0.5 / ratio : 0.5 / (1.0 - ratio);
    }

    public static boolean appliesTo(ServerLevel level) {
        return level.dimension().location().getNamespace().equals(VMDieCore.MOD_ID)
                && !(level instanceof DungeonLevel)
                && !level.dimensionType().hasFixedTime()
                && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
    }

    public static void onServerStarted(ServerStartedEvent event) {
        ratio = store(event.getServer()).ratio;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (appliesTo(level)) {
                apply(level);
            }
        }
        VMDieCore.LOGGER.info("白昼比例：{}", ratio);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        ratio = DEFAULT_RATIO;
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (appliesTo(level)) {
                apply(level);
            }
        }
    }

    public static void set(MinecraftServer server, double newRatio) {
        ratio = newRatio;
        Store store = store(server);
        store.ratio = newRatio;
        store.setDirty();
        for (ServerLevel level : server.getAllLevels()) {
            if (appliesTo(level)) {
                apply(level);
            }
        }
    }

    private static void apply(ServerLevel level) {
        level.setDayTimePerTick((float) rateAt(level.getDayTime(), ratio));
    }

    private static Store store(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(Store::new, Store::load), DATA_NAME);
    }

    public static final class Store extends SavedData {
        double ratio = DEFAULT_RATIO;

        static Store load(CompoundTag tag, HolderLookup.Provider registries) {
            Store store = new Store();
            double value = tag.getDouble("ratio");
            store.ratio = value > 0.0 && value < 1.0 ? value : DEFAULT_RATIO;
            return store;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putDouble("ratio", ratio);
            return tag;
        }
    }

    private DayCycle() {
    }
}
