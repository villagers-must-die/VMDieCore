package org.dishanhai.vmdiecore.registry;

import net.minecraft.core.registries.Registries;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import org.dishanhai.vmdiecore.ui.DungeonConsoleMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.block.BasementBlock;
import org.dishanhai.vmdiecore.block.DungeonConsoleBlock;
import org.dishanhai.vmdiecore.block.DungeonConsoleBlockEntity;
import org.dishanhai.vmdiecore.block.TransferBlock;
import org.dishanhai.vmdiecore.block.WaypointBlock;
import org.dishanhai.vmdiecore.block.WaypointBlockEntity;
import org.dishanhai.vmdiecore.entity.GrudgeSpirit;

public final class VMDRegistries {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, VMDieCore.MOD_ID);
    public static final DeferredHolder<MenuType<?>, MenuType<ModularUIContainerMenu>> CONSOLE_MENU =
            MENUS.register("dungeon_console", () -> IMenuTypeExtension.create(DungeonConsoleMenu::create));

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, VMDieCore.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, VMDieCore.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, VMDieCore.MOD_ID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, VMDieCore.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, VMDieCore.MOD_ID);

    public static final DeferredHolder<Block, DungeonConsoleBlock> DUNGEON_CONSOLE =
            BLOCKS.register("dungeon_console", () -> new DungeonConsoleBlock(BlockBehaviour.Properties.of()
                    .strength(3.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)));

    // 传送点方块：存 (groupA, groupB, tag)，不可破坏，仅创造模式可改数据
    public static final DeferredHolder<Block, WaypointBlock> VISIT_POINT =
            BLOCKS.register("visit_point_block", () -> new WaypointBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .sound(SoundType.METAL)));

    public static final DeferredHolder<Item, BlockItem> VISIT_POINT_ITEM =
            ITEMS.register("visit_point_block", () -> new BlockItem(VISIT_POINT.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WaypointBlockEntity>> VISIT_POINT_BE =
            BLOCK_ENTITIES.register("visit_point_block",
                    () -> BlockEntityType.Builder.of(WaypointBlockEntity::new, VISIT_POINT.get()).build(null));

    // 基地方块：记录回程坐标
    public static final DeferredHolder<Block, BasementBlock> BASEMENT =
            BLOCKS.register("basement_block", () -> new BasementBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .sound(SoundType.STONE)));

    public static final DeferredHolder<Item, BlockItem> BASEMENT_ITEM =
            ITEMS.register("basement_block", () -> new BlockItem(BASEMENT.get(), new Item.Properties()));

    // 中转方块：地图内唯一，导出时只保留一个
    public static final DeferredHolder<Block, TransferBlock> TRANSFER =
            BLOCKS.register("transfer_block", () -> new TransferBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .sound(SoundType.METAL)));

    public static final DeferredHolder<Item, BlockItem> TRANSFER_ITEM =
            ITEMS.register("transfer_block", () -> new BlockItem(TRANSFER.get(), new Item.Properties()));

    public static final DeferredHolder<Item, BlockItem> DUNGEON_CONSOLE_ITEM =
            ITEMS.register("dungeon_console", () -> new BlockItem(DUNGEON_CONSOLE.get(), new Item.Properties()));

    public static final DeferredHolder<Item, Item> EMERGENCY_ESCAPE_DEVICE =
            ITEMS.register("emergency_escape_device", () -> new org.dishanhai.vmdiecore.item.EmergencyEscapeDeviceItem(
                    new Item.Properties().stacksTo(16)));

    public static final DeferredHolder<EntityType<?>, EntityType<GrudgeSpirit>> GRUDGE_SPIRIT =
            ENTITIES.register("grudge_spirit", () -> EntityType.Builder.of(GrudgeSpirit::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(8)
                    .build("grudge_spirit"));

    // Entity types register before items, so the egg can bind the type eagerly.
    public static final DeferredHolder<Item, SpawnEggItem> GRUDGE_SPIRIT_EGG =
            ITEMS.register("grudge_spirit_spawn_egg",
                    () -> new SpawnEggItem(GRUDGE_SPIRIT.get(), 0x2E1A3B, 0xB7E0C4, new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DungeonConsoleBlockEntity>> CONSOLE_BE =
            BLOCK_ENTITIES.register("dungeon_console",
                    () -> BlockEntityType.Builder.of(DungeonConsoleBlockEntity::new, DUNGEON_CONSOLE.get()).build(null));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB =
            TABS.register("vmdiecore", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.vmdiecore"))
                    .icon(() -> new ItemStack(DUNGEON_CONSOLE_ITEM.get()))
                    .displayItems((params, output) -> {
                        output.accept(DUNGEON_CONSOLE_ITEM.get());
                        output.accept(VISIT_POINT_ITEM.get());
                        output.accept(BASEMENT_ITEM.get());
                        output.accept(TRANSFER_ITEM.get());
                        output.accept(EMERGENCY_ESCAPE_DEVICE.get());
                        output.accept(GRUDGE_SPIRIT_EGG.get());
                    })
                    .build());

    public static void register(IEventBus bus) {
        MENUS.register(bus);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        TABS.register(bus);
    }

    private VMDRegistries() {
    }
}
