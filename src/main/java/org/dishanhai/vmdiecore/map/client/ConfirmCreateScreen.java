package org.dishanhai.vmdiecore.map.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.dishanhai.vmdiecore.map.MapNetwork;

/** 「确定」的二次确认：第一行提示，第二行继续/取消。 */
public class ConfirmCreateScreen extends Screen {
    private final Screen parent;
    private final MapNetwork.ConfirmConsole payload;

    public ConfirmCreateScreen(Screen parent, MapNetwork.ConfirmConsole payload) {
        super(Component.translatable("screen.vmdiecore.create.title"));
        this.parent = parent;
        this.payload = payload;
    }

    @Override
    protected void init() {
        int centerX = width / 2;
        int top = height / 2 + 4;
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.continue"), button -> {
            PacketDistributor.sendToServer(payload);
            onClose();
        }).bounds(centerX - 105, top, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.cancel"), button -> onClose())
                .bounds(centerX + 5, top, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 24, 0xFFDD55);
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
