package org.dishanhai.vmdiecore.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.dishanhai.vmdiecore.map.MapExporter;
import org.dishanhai.vmdiecore.map.MapService;

import java.io.IOException;

/** 地图导出命令。 */
public final class MapCommands {
    private static final int MIN_COORD = -30_000_000;
    private static final int MAX_COORD = 30_000_000;

    public static void register(RegisterCommandsEvent event) {
        String usage = "用法：/vmdmapexport <名称> <起始X> <起始Z> <终点X> <终点Z>（忽略 Y 轴，导出两平面坐标覆盖的所有区块柱）";
        event.getDispatcher().register(Commands.literal("vmdmapexport")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    context.getSource().sendFailure(Component.literal(usage));
                    return 0;
                })
                .then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("x1", IntegerArgumentType.integer(MIN_COORD, MAX_COORD))
                                .then(Commands.argument("z1", IntegerArgumentType.integer(MIN_COORD, MAX_COORD))
                                        .then(Commands.argument("x2", IntegerArgumentType.integer(MIN_COORD, MAX_COORD))
                                                .then(Commands.argument("z2", IntegerArgumentType.integer(MIN_COORD, MAX_COORD))
                                                        .executes(MapCommands::export)))))));
    }

    private static int export(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        int x1 = IntegerArgumentType.getInteger(context, "x1");
        int z1 = IntegerArgumentType.getInteger(context, "z1");
        int x2 = IntegerArgumentType.getInteger(context, "x2");
        int z2 = IntegerArgumentType.getInteger(context, "z2");
        ServerLevel level = source.getLevel();
        try {
            MapExporter.Result result = MapExporter.export(level, x1, z1, x2, z2, name);
            int minX = Math.min(x1, x2);
            int maxX = Math.max(x1, x2);
            int minZ = Math.min(z1, z2);
            int maxZ = Math.max(z1, z2);
            source.sendSuccess(() -> Component.literal("已导出 " + result.name()
                    + "（X " + minX + ".." + maxX + "，Z " + minZ + ".." + maxZ + "，Y 全高），区块 "
                    + result.chunks() + "，实体 " + result.entities() + "，POI " + result.pois()
                    + "，点位组 " + result.groups() + "，点位 " + result.points()
                    + "，中转点 " + (result.hasTransfer() ? "已记录" : "缺失")), false);
            if (result.points() == 0 || !result.hasTransfer()) {
                int[] bounds = MapService.chunkBounds(result.origin(), result.size().getX(), result.size().getZ());
                String missing = (result.points() == 0 && !result.hasTransfer()) ? "点位方块和中转方块"
                        : (result.points() == 0 ? "点位方块" : "中转方块");
                source.sendSystemMessage(Component.literal("提示：本次未识别到" + missing + "。选区覆盖的完整区块柱为方块 x="
                        + bounds[0] * 16 + ".." + ((bounds[2] + 1) * 16 - 1) + "、z="
                        + bounds[1] * 16 + ".." + ((bounds[3] + 1) * 16 - 1)
                        + "（Y 不限），点位/中转方块必须位于该 X/Z 范围内，请核对坐标后重新导出。"));
            }
            return 1;
        } catch (IOException exception) {
            source.sendFailure(Component.literal("导出失败：" + exception.getMessage()));
            return 0;
        }
    }

    private MapCommands() {
    }
}
