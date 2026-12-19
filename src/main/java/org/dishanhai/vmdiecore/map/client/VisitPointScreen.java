package org.dishanhai.vmdiecore.map.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.dishanhai.vmdiecore.map.MapNetwork;

/**
 * 传送点方块配置界面：三个输入框水平排列（A、B、标签）。
 * 模板界面，后续只替换背景贴图即可。
 */
public class VisitPointScreen extends Screen {
    private final MapNetwork.OpenVisitPoint data;
    private EditBox fieldA;
    private EditBox fieldB;
    private EditBox fieldTag;

    public VisitPointScreen(MapNetwork.OpenVisitPoint data) {
        super(Component.translatable("screen.vmdiecore.visit_point"));
        this.data = data;
    }

    @Override
    protected void init() {
        int centerX = width / 2;
        int top = height / 2 - 22;
        int fieldWidth = 56;
        int gap = 6;
        int startX = centerX - (fieldWidth * 3 + gap * 2) / 2;

        fieldA = new EditBox(font, startX, top, fieldWidth, 18, Component.literal("A"));
        fieldA.setValue(Integer.toString(data.groupA()));
        fieldB = new EditBox(font, startX + fieldWidth + gap, top, fieldWidth, 18, Component.literal("B"));
        fieldB.setValue(Integer.toString(data.groupB()));
        fieldTag = new EditBox(font, startX + (fieldWidth + gap) * 2, top, fieldWidth, 18, Component.literal("tag"));
        fieldTag.setValue(data.tag());
        fieldTag.setMaxLength(16);

        addRenderableWidget(fieldA);
        addRenderableWidget(fieldB);
        addRenderableWidget(fieldTag);

        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.save"), button -> save())
                .bounds(centerX - 52, top + 30, 48, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.vmdiecore.cancel"), button -> onClose())
                .bounds(centerX + 4, top + 30, 48, 18).build());
    }

    private void save() {
        int a = parseInt(fieldA.getValue());
        int b = parseInt(fieldB.getValue());
        String tag = fieldTag.getValue().trim();
        PacketDistributor.sendToServer(new MapNetwork.SaveVisitPoint(data.pos(), a, b, tag));
        onClose();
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
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 46, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
