package org.dishanhai.vmdiecore.map.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.dishanhai.vmdiecore.map.MapNetwork;

/** 删除地图维度的二次确认弹窗。 */
public class ConfirmDeleteScreen extends Screen {
    private final Screen parent;
    private final net.minecraft.core.BlockPos pos;

    public ConfirmDeleteScreen(Screen parent, net.minecraft.core.BlockPos pos) {
        super(Component.translatable("screen.vmdiecore.delete.title"));
        this.parent = parent;
        this.pos = pos;
    }

    @Override
    protected void init() {
        int centerX = width / 2;
        int top = height / 2 - 10;
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.delete.confirm"), button -> {
            PacketDistributor.sendToServer(new MapNetwork.DeleteConsole(pos));
            onClose();
        }).bounds(centerX - 105, top, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.cancel"), button -> onClose())
                .bounds(centerX + 5, top, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 30, 0xFF5555);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
