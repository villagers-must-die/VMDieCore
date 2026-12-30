package org.dishanhai.vmdiecore.command;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.dishanhai.vmdiecore.day.DayCycle;

/** /vmdday [比例]：调节 vmd 维度白昼与黑夜的真实时长。 */
public final class DayCommands {

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vmdday")
                .requires(source -> source.hasPermission(2))
                .executes(DayCommands::show)
                .then(Commands.argument("ratio", DoubleArgumentType.doubleArg(0.01, 0.99))
                        .suggests((context, builder) -> {
                            for (String value : new String[]{"0.1", "0.2", "0.3", "0.4", "0.5", "0.6", "0.7", "0.8", "0.9"}) {
                                builder.suggest(value);
                            }
                            return builder.buildFuture();
                        })
                        .executes(DayCommands::set)));
    }

    private static int show(CommandContext<CommandSourceStack> context) {
        context.getSource().sendSuccess(() -> Component.literal(describe(DayCycle.ratio())), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> context) {
        double ratio = DoubleArgumentType.getDouble(context, "ratio");
        if (!(ratio > 0.0 && ratio < 1.0)) {
            context.getSource().sendFailure(Component.literal("比例必须在 0 与 1 之间"));
            return 0;
        }
        DayCycle.set(context.getSource().getServer(), ratio);
        context.getSource().sendSuccess(() -> Component.literal("已设置 " + describe(ratio)), true);
        return 1;
    }

    private static String describe(double ratio) {
        long day = Math.round(24000.0 * ratio);
        long night = 24000L - day;
        return String.format("白昼比例 %.2f：白昼 %d tick（%.2f×），黑夜 %d tick（%.2f×）",
                ratio, day, day / 12000.0, night, night / 12000.0);
    }

    private DayCommands() {
    }
}
