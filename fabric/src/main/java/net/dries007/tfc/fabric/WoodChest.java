/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

final class WoodChest extends ChestBlock
{
    static BlockEntityType<Data> type, trappedType;
    static MenuType<RestrictedMenu> menu2, menu4;
    final String wood;
    final boolean trapped;

    static void register(Iterable<String> species)
    {
        menu2 = Registry.register(BuiltInRegistries.MENU, LFC.id("chest_9x2"),
            new MenuType<>((id, inventory) -> new RestrictedMenu(menu2, id, inventory, new SimpleContainer(18), 2), FeatureFlags.VANILLA_SET));
        menu4 = Registry.register(BuiltInRegistries.MENU, LFC.id("chest_9x4"),
            new MenuType<>((id, inventory) -> new RestrictedMenu(menu4, id, inventory, new SimpleContainer(36), 4), FeatureFlags.VANILLA_SET));
        final List<Block> normal = new ArrayList<>(), trapped = new ArrayList<>();
        for (String name : species)
        {
            final Block chest = LFC.block("wood/chest/" + name, p -> new WoodChest(p, name, false));
            final Block trap = LFC.block("wood/trapped_chest/" + name, p -> new WoodChest(p, name, true));
            normal.add(chest);
            trapped.add(trap);
            FlammableBlockRegistry.getDefaultInstance().add(chest, 5, 5);
            FlammableBlockRegistry.getDefaultInstance().add(trap, 5, 5);
        }
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("chest"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(type, pos, state), normal.toArray(Block[]::new)).build());
        trappedType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("trapped_chest"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new Data(trappedType, pos, state), trapped.toArray(Block[]::new)).build());
    }

    private WoodChest(Properties p, String wood, boolean trapped)
    {
        super(() -> trapped ? trappedType : type, SoundEvents.CHEST_OPEN, SoundEvents.CHEST_CLOSE,
            p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).ignitedByLava());
        this.wood = wood;
        this.trapped = trapped;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(trapped ? trappedType : type, pos, state); }
    @Override protected Stat<Identifier> getOpenChestStat() { return Stats.CUSTOM.get(trapped ? Stats.TRIGGER_TRAPPED_CHEST : Stats.OPEN_CHEST); }
    @Override protected boolean isSignalSource(BlockState state) { return trapped; }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) { return trapped ? Math.clamp(ChestBlockEntity.getOpenCount(level, pos), 0, 15) : 0; }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) { return direction == Direction.UP ? ownSignal(state, level, pos) : 0; }

    private static final DoubleBlockCombiner.Combiner<ChestBlockEntity, Optional<MenuProvider>> COMBINER = new DoubleBlockCombiner.Combiner<>()
    {
        @Override public Optional<MenuProvider> acceptDouble(ChestBlockEntity left, ChestBlockEntity right)
        {
            return Optional.of(new MenuProvider()
            {
                @Override public Component getDisplayName()
                {
                    return left.hasCustomName() ? left.getDisplayName() : right.hasCustomName() ? right.getDisplayName() : Component.translatable("container.chestDouble");
                }
                @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player)
                {
                    if (!left.canOpen(player) || !right.canOpen(player)) return null;
                    left.unpackLootTable(player);
                    right.unpackLootTable(player);
                    return new RestrictedMenu(menu4, id, inventory, new CompoundContainer(left, right), 4);
                }
            });
        }
        @Override public Optional<MenuProvider> acceptSingle(ChestBlockEntity chest) { return Optional.of(chest); }
        @Override public Optional<MenuProvider> acceptNone() { return Optional.empty(); }
    };

    @Override protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos)
    {
        return combine(state, level, pos, false).apply(COMBINER).orElse(null);
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        List<ItemStack> drops = super.getDrops(state, params);
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved != null && data.getLevel() != null)
            for (ItemStack stack : drops) if (stack.is(asItem()))
            {
                var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, data.getLevel().registryAccess());
                data.saveCustomOnly(output);
                stack.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(data.getType(), output.buildResult()));
            }
        return drops;
    }

    static final class Data extends ChestBlockEntity
    {
        private CompoundTag unresolved;
        Data(BlockEntityType<?> type, BlockPos pos, BlockState state)
        {
            super(type, pos, state);
            setItems(NonNullList.withSize(18, ItemStack.EMPTY));
        }
        @Override public int getContainerSize() { return 18; }
        @Override protected void loadAdditional(ValueInput input)
        {
            unresolved = PotterySavedInventory.load(input, "wood_chest_unknown", NonNullList.withSize(18, ItemStack.EMPTY));
            super.loadAdditional(input);
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if (unresolved != null && unresolved.contains("Items")) output.store("Items", PotteryLegacyComponents.RAW_TAG, unresolved.get("Items"));
        }
        @Override public boolean canOpen(Player player)
        {
            if (unresolved != null)
            {
                if (!player.level().isClientSide()) player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", getBlockState().getBlock().getName()));
                return false;
            }
            return super.canOpen(player);
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        { if (unresolved == null) super.preRemoveSideEffects(pos, state); }

        @Override public boolean canPlaceItem(int slot, ItemStack stack) { return valid(stack, level != null && level.isClientSide()); }
        @Override protected AbstractContainerMenu createMenu(int id, Inventory inventory)
        {
            if (level instanceof net.minecraft.server.level.ServerLevel server) PestAnimal.opened(server, worldPosition, this, inventory.player);
            return new RestrictedMenu(menu2, id, inventory, this, 2); }
        @Override protected void signalOpenCount(Level level, BlockPos pos, BlockState state, int oldCount, int newCount)
        {
            super.signalOpenCount(level, pos, state, oldCount, newCount);
            if (state.getBlock() instanceof WoodChest chest && chest.trapped && oldCount != newCount)
            {
                level.updateNeighborsAt(pos, chest);
                level.updateNeighborsAt(pos.below(), chest);
            }
        }
    }

    private static boolean valid(ItemStack stack, boolean client)
    {
        return ItemSizeManager.get(stack).getSize(stack).isEqualOrSmallerThan((client ? TFCConfig.CLIENT_SERVER : TFCConfig.SERVER).chestMaximumItemSize.get());
    }

    static final class RestrictedMenu extends ChestMenu
    {
        private final boolean client;
        RestrictedMenu(MenuType<?> type, int id, Inventory inventory, Container chest, int rows) { super(type, id, inventory, chest, rows); client = inventory.player.level().isClientSide(); }
        @Override public ItemStack quickMoveStack(Player player, int index)
        {
            Slot slot = slots.get(index);
            if (slot.getSection() == Slot.Section.CONTAINER && slot.hasItem() && !slot.mayPlace(slot.getItem())) return ItemStack.EMPTY;
            return super.quickMoveStack(player, index);
        }
        @Override protected Slot addSlot(Slot slot)
        {
            if (slot.getSection() == Slot.Section.CONTAINER)
            {
                slot = new Slot(slot.container, slot.getContainerSlot(), slot.x, slot.y, Slot.Section.CONTAINER)
                {
                    @Override public boolean mayPlace(ItemStack stack) { return super.mayPlace(stack) && valid(stack, client); }
                };
            }
            return super.addSlot(slot);
        }
    }
}
