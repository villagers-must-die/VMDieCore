package org.dishanhai.vmdiecore.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.dishanhai.vmdiecore.map.MapExporter;
import org.dishanhai.vmdiecore.map.MapService;

import java.io.IOException;

/** 地图导出命令。 */
public final class MapCommands {

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vmdmapexport")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .executes(MapCommands::export)))));
    }

    private static int export(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "name");
        BlockPos from = BlockPosArgument.getBlockPos(context, "from");
        BlockPos to = BlockPosArgument.getBlockPos(context, "to");
        ServerLevel level = source.getLevel();
        try {
            MapExporter.Result result = MapExporter.export(level, from, to, name);
            source.sendSuccess(() -> Component.literal("已导出 " + result.name()
                    + "（" + result.size().getX() + "×" + result.size().getY() + "×" + result.size().getZ()
                    + "，按完整区块柱保存），区块 " + result.chunks() + "，实体 " + result.entities()
                    + "，POI " + result.pois() + "，点位组 " + result.groups() + "，点位 " + result.points()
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
