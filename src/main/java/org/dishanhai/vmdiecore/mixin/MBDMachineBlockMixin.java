package org.dishanhai.vmdiecore.mixin;

import com.lowdragmc.mbd2.common.block.MBDMachineBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让 MBD2 机器方块对原版红石比较器"可见"。
 *
 * 背景（实测结论）：
 *   MBD2 的 MBDMachineBlock 只重写了
 *       getAnalogOutputSignal(BlockState, Level, BlockPos) -> MBDMachine.getAnalogOutputSignal()
 *   却没有重写 hasAnalogOutputSignal(BlockState)。
 *   原版在读取模拟信号前会先问这个开关，默认 false 时直接返回 0，
 *   所以即使 KubeJS 调了 machine.setAnalogOutputSignal(n)，比较器也永远读到 0。
 *
 * 对照组：AE2 的 AEBaseEntityBlock、铁砧工艺的 ChargerBlock 等能出比较器信号的方块，
 *   都是 hasAnalogOutputSignal + getAnalogOutputSignal 成对重写的。
 *
 * 本 mixin 只补"开关"，数值仍然由 MBD2 自己的实现决定：
 *   getAnalogOutputSignal -> MBDMachine.analogOutputSignal（KubeJS 侧已按 stage 写入 0/1/2/3）
 *
 * 为什么注入 BlockBehaviour 而不是"给 MBDMachineBlock 加一个同名方法"：
 *   hasAnalogOutputSignal 是 BlockBehaviour 的成员，MBD2 并未声明它。给 MBDMachineBlock 新增
 *   这个签名的方法必须 @Mixin(remap = false)，而正式环境里原版方法名会被重映射成 SRG 名，
 *   未重映射的新方法不会覆盖父类方法——开发环境能测通，发布包里会静默失效（比较器恒为 0）。
 *   注入原版 BlockBehaviour 走正常重映射，只对 MBDMachineBlock 实例放行，不影响其它模组的方块。
 */
@Mixin(BlockBehaviour.class)
abstract class MBDMachineBlockMixin {

    /**
     * 目标方法的真实签名（1.21.1）：
     *   protected boolean hasAnalogOutputSignal(BlockState state)
     */
    @Inject(
            method = "hasAnalogOutputSignal(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void vmdiecore$mbd2MachineHasAnalogOutputSignal(BlockState state,
            CallbackInfoReturnable<Boolean> result) {
        if (state.getBlock() instanceof MBDMachineBlock) {
            result.setReturnValue(true);
        }
    }
}
