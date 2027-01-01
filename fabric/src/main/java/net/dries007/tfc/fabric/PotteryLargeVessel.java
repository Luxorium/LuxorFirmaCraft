/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.item.component.SeededContainerLoot;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;

final class PotteryLargeVessel extends BaseEntityBlock implements net.dries007.tfc.fabric.common.component.size.IItemSize
{
    private static final BooleanProperty SEALED = BooleanProperty.create("sealed"), POWERED = BooleanProperty.create("powered");
    private static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape OPEN = box(3, 0, 3, 13, 10, 13);
    private static final VoxelShape CLOSED = Shapes.or(OPEN, box(2.5, 9.5, 2.5, 13.5, 11, 13.5), box(7, 11, 7, 9, 12, 9));
    private static BlockEntityType<Data> type;
    private static final ExtendedMenuType<Menu, BlockPos> MENU = new ExtendedMenuType<>(Menu::new, BlockPos.STREAM_CODEC);
    private static final List<String> COLORS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");

    static void register()
    {
        List<Block> blocks = new ArrayList<>();
        blocks.add(registerVessel("ceramic/large_vessel"));
        for (String color : COLORS) blocks.add(registerVessel("ceramic/large_vessel/" + color));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("large_vessel"), FabricBlockEntityTypeBuilder.create(Data::new, blocks.toArray(Block[]::new)).build());
        Registry.register(BuiltInRegistries.MENU, LFC.id("large_vessel"), MENU);
        ItemStorage.SIDED.registerForBlockEntity((data, direction) -> data.ready() && (direction == null || TFCConfig.SERVER.largeVesselEnableAutomation.get())
            ? ContainerStorage.of(data, direction) : net.fabricmc.fabric.api.transfer.v1.storage.Storage.empty(), type);
    }
    private static Block registerVessel(String id)
    {
        Block block=LFC.blockOnly(id,PotteryLargeVessel::new);
        LFC.item(id,properties -> new VesselBlockItem(block,properties.useBlockDescriptionPrefix().stacksTo(net.dries007.tfc.fabric.common.component.size.Weight.HEAVY.stackSize)));
        return block;
    }
    private static final class VesselBlockItem extends net.minecraft.world.item.BlockItem
    {
        VesselBlockItem(Block block,net.minecraft.world.item.Item.Properties properties){super(block,properties);}
        @Override public java.util.Optional<net.minecraft.world.inventory.tooltip.TooltipComponent> getTooltipImage(ItemStack stack)
        { return VesselTooltip.forLarge(stack); }
    }
    private PotteryLargeVessel(Properties p)
    {
        super(p.strength(2.5f).sound(BlockSoundSets.STONE).noOcclusion());
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(SEALED, false).setValue(POWERED, false));
    }
    @Override public net.dries007.tfc.fabric.common.component.size.Size getSize(ItemStack stack)
    { return net.dries007.tfc.fabric.common.component.size.Size.HUGE; }
    @Override public net.dries007.tfc.fabric.common.component.size.Weight getWeight(ItemStack stack)
    {
        boolean sealed = stack.has(PotteryLegacyComponents.CONTENTS) || stack.has(DataComponents.CONTAINER)
            || Boolean.TRUE.equals(stack.getOrDefault(DataComponents.BLOCK_STATE,net.minecraft.world.item.component.BlockItemStateProperties.EMPTY).get(SEALED));
        return sealed ? net.dries007.tfc.fabric.common.component.size.Weight.VERY_HEAVY : net.dries007.tfc.fabric.common.component.size.Weight.HEAVY;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, SEALED, POWERED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext context) { return s.getValue(SEALED) ? CLOSED : OPEN; }
    @Override protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) { return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP); }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        final List<ItemStack> drops = new ArrayList<>(super.getDrops(state, params));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.getLevel() != null)
            ContainerLoot.transfer(drops, this, () -> data.vesselItem(state));
        return drops;
    }

    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    {
        if(state.getValue(SEALED) && level.getBlockEntity(pos) instanceof Data data) return data.vesselItem(state);
        ItemStack stack=super.getCloneItemStack(level,pos,state,includeData);modifyWeight(stack);return stack;
    }
    @Override protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation)
    { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state, net.minecraft.world.level.block.Mirror mirror)
    { return state.setValue(FACING, mirror.mirror(state.getValue(FACING))); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final ItemStack item = context.getItemInHand();
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection()).setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()))
            .setValue(SEALED, item.has(PotteryLegacyComponents.CONTENTS) || item.has(DataComponents.CONTAINER));
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    { return canSurvive(state, level, pos) ? state : Blocks.AIR.defaultBlockState(); }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    { return interact(state, level, pos, player); }
    @Override protected InteractionResult useItemOn(ItemStack item, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    { return interact(state, level, pos, player); }
    private InteractionResult interact(BlockState state, Level level, BlockPos pos, Player player)
    {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data)
        {
            if (!data.ready())
            {
                player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", state.getBlock().getName()));
                return InteractionResult.CONSUME;
            }
            if (player.isShiftKeyDown()) data.setSealed(server, !state.getValue(SEALED), state.getValue(POWERED));
            else if (player instanceof ServerPlayer sp)
            {
                data.unpackLootTable(player);
                if (!data.sealed()) PestAnimal.opened(server, pos, data, player);
                sp.openMenu(new ExtendedMenuProvider<BlockPos>()
                {
                    @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return pos; }
                    @Override public Component getDisplayName() { return data.name(); }
                    @Override public Menu createMenu(int id, Inventory inventory, Player viewer) { return new Menu(id, inventory, pos, data); }
                });
            }
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block source, Orientation orientation, boolean moved)
    {
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof Data data)) return;
        boolean signal = level.hasNeighborSignal(pos);
        if (TFCConfig.SERVER.largeVesselEnableRedstoneSeal.get() && signal != state.getValue(POWERED)) data.setSealed(server, signal, signal);
    }

    static final class Data extends BlockEntity implements RandomizableContainer, WorldlyContainer
    {
        private final NonNullList<ItemStack> items = NonNullList.withSize(9, ItemStack.EMPTY);
        private ResourceKey<LootTable> lootTable;
        private long lootSeed;
        private Component customName;
        private Tag pendingContents, pendingVanillaRaw;
        private final java.util.List<Tag> pendingVanillaAlternates = new java.util.ArrayList<>();
        private ItemContainerContents pendingVanilla;
        private CompoundTag pendingInventory;
        private Tag pendingInventoryRaw, pendingRootItemsRaw;
        Data(BlockPos pos, BlockState state) { super(type, pos, state); }
        boolean sealed() { return getBlockState().getValue(SEALED); }
        boolean ready()
        {
            if (level == null || pendingInventory != null || pendingInventoryRaw != null || pendingRootItemsRaw != null || !pendingVanillaAlternates.isEmpty()) return false;
            if (pendingVanillaRaw != null)
            {
                if(pendingVanilla!=null)return false;
                final var ops=level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
                final var decoded=ItemContainerContents.CODEC.parse(ops,pendingVanillaRaw).result();
                if(decoded.isEmpty())return false;
                pendingVanilla=decoded.get();pendingVanillaRaw=null;
            }
            if (pendingVanilla != null)
            {
                if(pendingContents!=null || pendingVanilla.size()>items.size() || items.stream().anyMatch(item -> !item.isEmpty()))return false;
                pendingVanilla.copyInto(items);pendingVanilla=null;setChanged();
            }
            if (pendingContents != null)
            {
                if(items.stream().anyMatch(item -> !item.isEmpty()))return false;
                final var decoded = PotteryLegacyComponents.decodeContents(pendingContents, level.registryAccess());
                if (decoded.isEmpty() || decoded.get().items().size() > items.size()) return false;
                for (int i = 0; i < decoded.get().items().size(); i++) items.set(i, decoded.get().items().get(i).copy());
                pendingContents = null;
                setChanged();
            }
            return true;
        }
        Component name() { return customName != null ? customName : Component.translatable("tfc.block_entity.large_vessel"); }
        @Override public ResourceKey<LootTable> getLootTable() { return lootTable; }
        @Override public void setLootTable(ResourceKey<LootTable> loot) { lootTable = loot; }
        @Override public long getLootTableSeed() { return lootSeed; }
        @Override public void setLootTableSeed(long seed) { lootSeed = seed; }
        void setSealed(ServerLevel server, boolean sealed, boolean powered)
        {
            if (!ready()) return;
            if (sealed != sealed())
            {
                unpackLootTable(null);
                for (ItemStack item : items) if (!item.isEmpty()) Survival.setPreserved(server, item, sealed);
                FirepitData.sound(server, worldPosition, sealed ? net.dries007.tfc.fabric.TFCSounds.CLOSE_VESSEL.get() : net.dries007.tfc.fabric.TFCSounds.OPEN_VESSEL.get());
            }
            server.setBlockAndUpdate(worldPosition, getBlockState().setValue(SEALED, sealed).setValue(POWERED, powered));
            setChanged();
        }
        @Override protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            items.clear();
            customName = BlockEntity.parseCustomNameSafe(input, "CustomName");
            pendingContents = input.read("tfcPendingContents", PotteryLegacyComponents.RAW_TAG).orElse(null);
            pendingVanillaRaw=input.read("tfcPendingVanilla",PotteryLegacyComponents.RAW_TAG).orElse(null);
            pendingVanillaAlternates.clear();
            input.read("tfcPendingVanillaExtra",PotteryLegacyComponents.RAW_TAG).ifPresent(pendingVanillaAlternates::add);
            input.read("tfcPendingVanillaAlternates",CompoundTag.CODEC.listOf()).ifPresent(list -> {
                for(CompoundTag entry:list) { Tag raw=entry.get("raw"); if(raw!=null)pendingVanillaAlternates.add(raw.copy()); }
            });
            input.read("tfcPendingVanillaComponent",PotteryLegacyComponents.RAW_TAG).ifPresent(raw -> {
                if(pendingVanillaRaw==null && pendingVanillaAlternates.isEmpty())pendingVanillaRaw=raw;
                else pendingVanillaAlternates.add(raw);
            });
            pendingVanilla=null;
            pendingInventory = null; pendingInventoryRaw = null; pendingRootItemsRaw = null;
            final var originalInventory=input.read("inventory",PotteryLegacyComponents.RAW_TAG);
            final var legacy=input.read("inventory",CompoundTag.CODEC);
            final var rootItems=input.read("Items",PotteryLegacyComponents.RAW_TAG);
            final boolean hasLoot=tryLoadLootTable(input);
            if(hasLoot)
            {
                if(originalInventory.isPresent())
                {
                    if(legacy.isPresent())pendingInventory=legacy.get().copy();
                    else pendingInventoryRaw=originalInventory.get().copy();
                }
                if(rootItems.isPresent())pendingRootItemsRaw=rootItems.get().copy();
            }
            else
            {
                if(originalInventory.isPresent() && legacy.isEmpty())pendingInventoryRaw=originalInventory.get().copy();
                if(originalInventory.isPresent() && rootItems.isPresent())pendingRootItemsRaw=rootItems.get().copy();
                if(legacy.isPresent() && legacy.get().contains("Items"))
                {
                    final var entries=ItemStackWithSlot.CODEC.listOf().parse(
                        input.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),legacy.get().get("Items")).result();
                    if(entries.isEmpty() || entries.get().stream().anyMatch(entry -> !entry.isValidInContainer(items.size()))
                        || entries.get().stream().map(ItemStackWithSlot::slot).distinct().count()!=entries.get().size())pendingInventory=legacy.get().copy();
                    else for(var entry:entries.get())items.set(entry.slot(),entry.stack());
                }
                else if(originalInventory.isEmpty() && rootItems.isPresent())
                {
                    final var entries=ItemStackWithSlot.CODEC.listOf().parse(
                        input.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),rootItems.get()).result();
                    if(entries.isEmpty() || entries.get().stream().anyMatch(entry -> !entry.isValidInContainer(items.size()))
                        || entries.get().stream().map(ItemStackWithSlot::slot).distinct().count()!=entries.get().size())pendingRootItemsRaw=rootItems.get().copy();
                    else for(var entry:entries.get())items.set(entry.slot(),entry.stack());
                }
            }
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if (customName != null) output.store("CustomName", ComponentSerialization.CODEC, customName);
            if (pendingContents != null) output.store("tfcPendingContents", PotteryLegacyComponents.RAW_TAG, pendingContents);
            if (pendingVanillaRaw != null) output.store("tfcPendingVanilla",PotteryLegacyComponents.RAW_TAG,pendingVanillaRaw);
            if (pendingVanilla != null) output.store("tfcPendingVanillaComponent",ItemContainerContents.CODEC,pendingVanilla);
            if (!pendingVanillaAlternates.isEmpty()) output.store("tfcPendingVanillaAlternates",CompoundTag.CODEC.listOf(),alternateTags());
            final boolean savedLoot=trySaveLootTable(output);
            if (pendingInventoryRaw != null) output.store("inventory",PotteryLegacyComponents.RAW_TAG,pendingInventoryRaw);
            else if (pendingInventory != null) output.store("inventory",CompoundTag.CODEC,pendingInventory);
            else if (!savedLoot)
            {
                ValueOutput inventory=output.child("inventory");
                inventory.putInt("Size",9);ContainerHelper.saveAllItems(inventory,items);
            }
            if(pendingRootItemsRaw!=null)output.store("Items",PotteryLegacyComponents.RAW_TAG,pendingRootItemsRaw);
        }
        @Override protected void applyImplicitComponents(DataComponentGetter components)
        {
            super.applyImplicitComponents(components);
            final Component componentName = components.get(DataComponents.CUSTOM_NAME);
            if(componentName!=null)customName=componentName;
            final SeededContainerLoot loot = components.get(DataComponents.CONTAINER_LOOT);
            if (loot != null) { lootTable = loot.lootTable(); lootSeed = loot.seed(); }
            final Tag saved = components.get(PotteryLegacyComponents.CONTENTS);
            final ItemContainerContents contents = components.get(DataComponents.CONTAINER);
            if(saved!=null)pendingContents=saved.copy();
            if(contents!=null && contents.size()>0)
            {
                // Legacy block-entity NBT is loaded before item components on placement.
                // Keep both representations if they coexist instead of overwriting either.
                if(pendingContents!=null || pendingInventory!=null || pendingInventoryRaw!=null || pendingRootItemsRaw!=null || pendingVanillaRaw!=null || !pendingVanillaAlternates.isEmpty() || contents.size()>items.size()
                    || items.stream().anyMatch(item -> !item.isEmpty()))pendingVanilla=contents;
                else contents.copyInto(items);
            }
        }
        @Override protected void collectImplicitComponents(DataComponentMap.Builder builder)
        {
            super.collectImplicitComponents(builder);
            if (customName != null) builder.set(DataComponents.CUSTOM_NAME, customName);
            if (lootTable != null) builder.set(DataComponents.CONTAINER_LOOT, new SeededContainerLoot(lootTable, lootSeed));
            if (pendingVanilla != null) builder.set(DataComponents.CONTAINER,pendingVanilla);
            if (sealed() && level != null && (pendingVanilla == null && pendingVanillaRaw == null && pendingVanillaAlternates.isEmpty() || pendingContents != null)) builder.set(PotteryLegacyComponents.CONTENTS, pendingContents != null ? pendingContents.copy()
                : PotteryLegacyComponents.encodeContents(items, level.registryAccess()));
        }
        private java.util.List<CompoundTag> alternateTags()
        {
            java.util.List<CompoundTag> result=new java.util.ArrayList<>();
            for(Tag raw:pendingVanillaAlternates) { CompoundTag entry=new CompoundTag();entry.put("raw",raw.copy());result.add(entry); }
            return result;
        }
        private CompoundTag nativeInventoryTag()
        {
            CompoundTag data=new CompoundTag(); data.putInt("Size",items.size());
            java.util.List<ItemStackWithSlot> entries=new java.util.ArrayList<>();
            for(int i=0;i<items.size();i++)if(!items.get(i).isEmpty())entries.add(new ItemStackWithSlot(i,items.get(i).copy()));
            data.put("Items",ItemStackWithSlot.CODEC.listOf().encodeStart(
                level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),entries).getOrThrow());
            return data;
        }
        private ItemStack vesselItem(BlockState state)
        {
            final ItemStack vessel = new ItemStack(state.getBlock().asItem());
            vessel.applyComponents(components());
            if (customName != null) vessel.set(DataComponents.CUSTOM_NAME, customName);
            if (lootTable != null) vessel.set(DataComponents.CONTAINER_LOOT, new SeededContainerLoot(lootTable, lootSeed));
            if (pendingVanilla != null) vessel.set(DataComponents.CONTAINER,pendingVanilla);
            if(state.getValue(SEALED) && (pendingVanillaRaw!=null || !pendingVanillaAlternates.isEmpty()))
                vessel.set(DataComponents.BLOCK_STATE,net.minecraft.world.item.component.BlockItemStateProperties.EMPTY.with(SEALED,true));
            final boolean retainKnown=items.stream().anyMatch(item -> !item.isEmpty())
                && (pendingContents!=null || pendingVanilla!=null || pendingVanillaRaw!=null || pendingRootItemsRaw!=null || !pendingVanillaAlternates.isEmpty());
            if (pendingInventory != null || pendingInventoryRaw != null || pendingRootItemsRaw != null || pendingVanillaRaw != null || !pendingVanillaAlternates.isEmpty() || retainKnown)
            {
                CompoundTag saved = new CompoundTag();
                saved.putString("id", "tfc:large_vessel");
                if(pendingInventoryRaw != null) saved.put("inventory",pendingInventoryRaw.copy());
                else if(pendingInventory != null) saved.put("inventory", pendingInventory.copy());
                else if(retainKnown) saved.put("inventory", nativeInventoryTag());
                if(pendingRootItemsRaw != null) saved.put("Items",pendingRootItemsRaw.copy());
                if(pendingVanillaRaw != null) saved.put("tfcPendingVanilla",pendingVanillaRaw.copy());
                if(!pendingVanillaAlternates.isEmpty())
                {
                    ListTag alternates=new ListTag();alternateTags().forEach(alternates::add);
                    saved.put("tfcPendingVanillaAlternates",alternates);
                }
                vessel.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, saved));
            }
            if (pendingContents != null || state.getValue(SEALED) && pendingVanilla == null && pendingVanillaRaw == null && pendingVanillaAlternates.isEmpty())
                vessel.set(PotteryLegacyComponents.CONTENTS, pendingContents != null ? pendingContents.copy()
                    : pendingInventory != null || pendingInventoryRaw != null ? new ListTag() : PotteryLegacyComponents.encodeContents(items, level.registryAccess()));
            ((PotteryLargeVessel)state.getBlock()).modifyWeight(vessel);
            return vessel;
        }
        @Override public void preRemoveSideEffects(BlockPos pos, BlockState state)
        {
            // BlockEntity would scatter every Container slot here, including a sealed inventory.
            if (!(level instanceof ServerLevel)) return;
            // getDrops may run after removal. Keep sealed and unresolved data until the table is evaluated.
            if (!state.getValue(SEALED) && pendingContents == null && pendingInventory == null && pendingInventoryRaw == null
                && pendingRootItemsRaw == null && pendingVanilla == null && pendingVanillaRaw == null && pendingVanillaAlternates.isEmpty())
            {
                for (ItemStack item : items) if (!item.isEmpty()) Block.popResource(level, pos, item.copyAndClear());
                items.clear();
            }
        }
        @Override public int getContainerSize() { return 9; }
        @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
        @Override public ItemStack getItem(int slot) { return ready() ? items.get(slot) : ItemStack.EMPTY; }
        @Override public ItemStack removeItem(int slot, int amount)
        { if(!ready())return ItemStack.EMPTY;ItemStack result = ContainerHelper.removeItem(items, slot, amount); if (!result.isEmpty()) setChanged(); return result; }
        @Override public ItemStack removeItemNoUpdate(int slot) { return ready() ? ContainerHelper.takeItem(items, slot) : ItemStack.EMPTY; }
        @Override public void setItem(int slot, ItemStack stack)
        {
            if(!ready())return;
            // RandomizableContainer fills sealed loot directly through setItem.
            // Store a preserved copy just as the upstream vessel inventory does.
            if(sealed() && !stack.isEmpty() && level instanceof ServerLevel server)
            { stack=stack.copy();Survival.setPreserved(server,stack,true); }
            items.set(slot, stack);setChanged();
        }
        @Override public void clearContent() { if(!ready())return;items.clear(); setChanged(); }
        @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }
        @Override public boolean canPlaceItem(int slot, ItemStack stack)
        { return ready() && !sealed() && !stack.isEmpty() && ItemSizeManager.get(stack).getSize(stack).isSmallerThan(Size.LARGE); }
        @Override public boolean canTakeItem(Container target, int slot, ItemStack stack) { return ready() && !sealed(); }
        @Override public int[] getSlotsForFace(Direction side) { return !TFCConfig.SERVER.largeVesselEnableAutomation.get() ? new int[0] : new int[] {0,1,2,3,4,5,6,7,8}; }
        @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side)
        { return TFCConfig.SERVER.largeVesselEnableAutomation.get() && side != Direction.DOWN && canPlaceItem(slot, stack); }
        @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side)
        { return TFCConfig.SERVER.largeVesselEnableAutomation.get() && side == Direction.DOWN && ready() && !sealed(); }
    }
    static final class Menu extends AbstractContainerMenu
    {
        final BlockPos pos;
        final Data data;
        final SimpleContainerData status;
        private Menu(int id, Inventory player, BlockPos pos) { this(id, player, pos, null); }
        Menu(int id, Inventory player, BlockPos pos, Data data)
        {
            super(MENU, id);
            this.pos = pos; this.data = data;
            final Container contents = data == null ? new SimpleContainer(9) : data;
            status = new SimpleContainerData(1);
            if (data != null) status.set(0, data.sealed() ? 1 : 0);
            addDataSlots(status);
            for (int i = 0; i < 9; i++)
            {
                final int slot = i;
                addSlot(new Slot(contents, i, 62 + (i % 3) * 18, 19 + (i / 3) * 18, Slot.Section.INPUT)
                {
                    @Override public boolean mayPlace(ItemStack stack)
                    {
                        return !sealed() && (data == null ? ItemSizeManager.get(stack).getSize(stack).isSmallerThan(Size.LARGE) : data.canPlaceItem(slot, stack));
                    }
                    @Override public boolean mayPickup(Player player) { return !sealed(); }
                });
            }
            addStandardInventorySlots(player, 8, 84);
        }
        boolean sealed() { return data == null ? status.get(0) != 0 : data.sealed(); }
        @Override public void broadcastChanges()
        {
            if (data != null) status.set(0, data.sealed() ? 1 : 0);
            super.broadcastChanges();
        }
        @Override public boolean clickMenuButton(Player player, int button)
        {
            if (button != 0 || data == null || !(player.level() instanceof ServerLevel server) || !stillValid(player) || !data.ready()) return false;
            data.setSealed(server, !data.sealed(), data.getBlockState().getValue(POWERED));
            broadcastChanges();
            return true;
        }
        @Override public boolean stillValid(Player player)
        { return data == null || !data.isRemoved() && player.level().getBlockEntity(pos) == data && player.isWithinBlockInteractionRange(pos, 4); }
        @Override public void clicked(int slot, int button, ContainerInput input, Player player)
        { if (!stillValid(player) || sealed() && slot >= 0 && slot < 9) return; super.clicked(slot, button, input, player); }
        @Override public ItemStack quickMoveStack(Player player, int index)
        {
            if (!stillValid(player) || sealed() || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
            Slot slot = getSlot(index);
            ItemStack source = slot.getItem();
            if (source.isEmpty()) return ItemStack.EMPTY;
            ItemStack copy = source.copy();
            if (index < 9 ? !moveItemStackTo(source, 9, slots.size(), true) : !moveItemStackTo(source, 0, 9, false)) return ItemStack.EMPTY;
            if (source.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
            slot.onTake(player, source);
            return copy;
        }
    }
}
