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
import org.dishanhai.vmdiecore.block.DungeonConsoleBlock;
import org.dishanhai.vmdiecore.block.DungeonConsoleBlockEntity;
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

    // 点位方块：不可破坏，仅创造模式可改数据
    public static final DeferredHolder<Block, WaypointBlock> WAYPOINT =
            BLOCKS.register("waypoint", () -> new WaypointBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .sound(SoundType.METAL)));

    public static final DeferredHolder<Item, BlockItem> WAYPOINT_ITEM =
            ITEMS.register("waypoint", () -> new BlockItem(WAYPOINT.get(), new Item.Properties()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<WaypointBlockEntity>> WAYPOINT_BE =
            BLOCK_ENTITIES.register("waypoint",
                    () -> BlockEntityType.Builder.of(WaypointBlockEntity::new, WAYPOINT.get()).build(null));

    public static final DeferredHolder<Item, BlockItem> DUNGEON_CONSOLE_ITEM =
            ITEMS.register("dungeon_console", () -> new BlockItem(DUNGEON_CONSOLE.get(), new Item.Properties()));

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
                    .displayItems((params, output) -> { output.accept(DUNGEON_CONSOLE_ITEM.get()); output.accept(WAYPOINT_ITEM.get()); output.accept(GRUDGE_SPIRIT_EGG.get()); })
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
