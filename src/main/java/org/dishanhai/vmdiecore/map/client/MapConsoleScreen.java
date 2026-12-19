package org.dishanhai.vmdiecore.map.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.dishanhai.vmdiecore.map.MapNetwork;

/**
 * 地牢控制台新界面：第一行选择地图文件，第二行三个输入框（A、B、标签）。
 * 目前是模板样式，背景贴图后续替换。
 */
public class MapConsoleScreen extends Screen {
    private final MapNetwork.OpenConsole data;
    private String selected;
    private EditBox fieldA;
    private EditBox fieldB;
    private EditBox fieldTag;
    private Button selectButton;

    public MapConsoleScreen(MapNetwork.OpenConsole data) {
        super(Component.translatable("screen.vmdiecore.console"));
        this.data = data;
        this.selected = data.selected();
    }

    @Override
    protected void init() {
        int centerX = width / 2;
        int top = height / 2 - 40;

        selectButton = Button.builder(selectLabel(), button -> cycleMap())
                .bounds(centerX - 110, top, 220, 18).build();
        addRenderableWidget(selectButton);

        int fieldWidth = 56;
        int gap = 6;
        int startX = centerX - (fieldWidth * 3 + gap * 2) / 2;
        fieldA = new EditBox(font, startX, top + 26, fieldWidth, 18, Component.literal("A"));
        fieldA.setValue(Integer.toString(data.groupA()));
        fieldB = new EditBox(font, startX + fieldWidth + gap, top + 26, fieldWidth, 18, Component.literal("B"));
        fieldB.setValue(Integer.toString(data.groupB()));
        fieldTag = new EditBox(font, startX + (fieldWidth + gap) * 2, top + 26, fieldWidth, 18, Component.literal("tag"));
        fieldTag.setValue(data.tag());
        fieldTag.setMaxLength(16);
        addRenderableWidget(fieldA);
        addRenderableWidget(fieldB);
        addRenderableWidget(fieldTag);

        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.confirm"), button -> confirm())
                .bounds(centerX - 78, top + 56, 48, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.delete"), button -> delete())
                .bounds(centerX - 24, top + 56, 48, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.cancel"), button -> onClose())
                .bounds(centerX + 30, top + 56, 48, 18).build());
    }

    private void delete() {
        net.minecraft.client.Minecraft.getInstance().setScreen(new ConfirmDeleteScreen(this, data.pos()));
    }

    private Component selectLabel() {
        String label = selected.isEmpty()
                ? Component.translatable("screen.vmdiecore.console.pick").getString()
                : selected;
        return Component.literal(label);
    }

    /** 第一行点击切换地图：按导入目录列表循环。 */
    private void cycleMap() {
        var maps = data.maps();
        if (maps.isEmpty()) {
            selected = "";
        } else {
            int index = maps.indexOf(selected);
            selected = maps.get((index + 1) % maps.size());
        }
        selectButton.setMessage(selectLabel());
    }

    private void confirm() {
        int a = parseInt(fieldA.getValue());
        int b = parseInt(fieldB.getValue());
        String tag = fieldTag.getValue().trim();
        net.minecraft.client.Minecraft.getInstance().setScreen(
                new ConfirmCreateScreen(this, new MapNetwork.ConfirmConsole(selected, a, b, tag, data.pos())));
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 62, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
