/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Map;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One-slot powder bowl shared by ceramic and placeable vanilla wooden bowls. */
final class GlassBowl extends BaseEntityBlock
{
    private static final TagKey<Item> SALTABLE = TagKey.create(Registries.ITEM, LFC.id("foods/can_be_salted"));
    private static final TagKey<Item> POWDERS = TagKey.create(Registries.ITEM, LFC.id("bowl_powders"));
    private static final Map<String, String> OPERATIONS = Map.ofEntries(
        Map.entry("amethyst", "amethyst"), Map.entry("soda_ash", "soda_ash"), Map.entry("sulfur", "sulfur"),
        Map.entry("hematite", "iron"), Map.entry("limonite", "iron"), Map.entry("magnetite", "iron"),
        Map.entry("ruby", "ruby"), Map.entry("lapis_lazuli", "lapis_lazuli"), Map.entry("pyrite", "pyrite"),
        Map.entry("sapphire", "sapphire"), Map.entry("native_gold", "gold"), Map.entry("graphite", "graphite"),
        Map.entry("native_copper", "copper"), Map.entry("malachite", "copper"), Map.entry("tetrahedrite", "copper"),
        Map.entry("garnierite", "nickel"), Map.entry("cassiterite", "tin"), Map.entry("native_silver", "silver"));
    private static final String[] POWDER_NAMES = {"charcoal", "coke", "flux", "kaolinite", "lime", "salt", "soda_ash", "wood_ash",
        "native_copper", "native_gold", "hematite", "native_silver", "cassiterite", "bismuthinite", "garnierite",
        "malachite", "magnetite", "limonite", "sphalerite", "tetrahedrite", "graphite", "saltpeter", "sulfur", "sylvite",
        "amethyst", "diamond", "emerald", "lapis_lazuli", "opal", "pyrite", "ruby", "sapphire", "topaz",
        "redstone", "glowstone", "blaze_powder", "gunpowder"};
    private static final IntegerProperty POWDER = IntegerProperty.create("powder", 0, POWDER_NAMES.length);
    private static final IntegerProperty AMOUNT = IntegerProperty.create("amount", 0, 16);
    private static BlockEntityType<Data> type;
    private static int powderIndex(ItemStack item)
    {
        if (item.isEmpty()) return 0;
        Identifier id = BuiltInRegistries.ITEM.getKey(item.getItem());
        String name = id.getNamespace().equals("tfc") && id.getPath().startsWith("powder/") ? id.getPath().substring(7)
            : id.getNamespace().equals("minecraft") ? (id.getPath().equals("glowstone_dust") ? "glowstone" : id.getPath()) : "";
        for (int i = 0; i < POWDER_NAMES.length; i++) if (POWDER_NAMES[i].equals(name)) return i + 1;
        return 6; // Upstream uses salt as its fallback texture.
    }
    static void register()
    {
        Block wooden = LFC.blockOnly("wooden_bowl", p -> new GlassBowl(p, true));
        Block ceramic = LFC.block("ceramic/bowl", p -> new GlassBowl(p, false));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("bowl"), FabricBlockEntityTypeBuilder.create(Data::new, wooden, ceramic).build());
        net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.registerForBlockEntity(Data::storage, type);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            ItemStack held = player.getItemInHand(hand);
            if (!held.is(Items.BOWL) || player.isShiftKeyDown() || hit.getDirection() != Direction.UP) return InteractionResult.PASS;
            BlockPos target = hit.getBlockPos().above();
            if (!level.getBlockState(target).canBeReplaced() || !wooden.defaultBlockState().canSurvive(level, target)
                || !level.mayInteract(player, target) || !player.mayUseItemAt(target, Direction.UP, held)) return InteractionResult.PASS;
            if (!level.isClientSide() && level.setBlockAndUpdate(target, wooden.defaultBlockState()))
            { if (!player.isCreative()) held.shrink(1); level.playSound(null, target, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 1f); }
            return InteractionResult.SUCCESS;
        });
    }
    private final boolean wooden;
    GlassBowl(Properties p, boolean wooden)
    {
        super(p.strength(.3f).sound(wooden ? BlockSoundSets.WOOD : BlockSoundSets.STONE).noOcclusion());
        this.wooden = wooden;
        registerDefaultState(defaultBlockState().setValue(POWDER, 0).setValue(AMOUNT, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(POWDER, AMOUNT); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> actual)
    { return l.isClientSide() ? null : createTickerHelper(actual, type, (level, pos, state, data) -> { if (data.needsVisual) data.refreshVisual(); }); }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData)
    { return wooden ? new ItemStack(Items.BOWL) : super.getCloneItemStack(level, pos, state, includeData); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos, state); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Block.box(2, 0, 2, 14, 3, 14); }
    @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p) { return GlassPour.supported(l, p); }
    @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction d, BlockPos n, BlockState neighbor, RandomSource r)
    { return d == Direction.DOWN && !canSurvive(s, l, p) ? Blocks.AIR.defaultBlockState() : s; }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data) || data.unresolved != null) return InteractionResult.PASS;
        ItemStack current = data.items.getFirst();
        GlassOperations glass = held.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        if (!glass.batch().isEmpty())
        {
            Identifier id = BuiltInRegistries.ITEM.getKey(current.getItem());
            String operation = id.getNamespace().equals("tfc") && id.getPath().startsWith("powder/") ? OPERATIONS.get(id.getPath().substring(7)) : null;
            if (operation == null) return InteractionResult.PASS;
            if (!level.isClientSide())
            {
                held.set(GlassOperations.TYPE, glass.append(LFC.id(operation))); current.shrink(1); data.setChanged();
                player.getCooldowns().addCooldown(held, 10);
                DeviceSounds.vanilla(level, pos, "block.sand.place");
            }
            return InteractionResult.SUCCESS;
        }
        if (held.is(SALTABLE) && LFC.id("powder/salt").equals(BuiltInRegistries.ITEM.getKey(current.getItem())))
        {
            if (SurvivalFood.profile(held) == null || Survival.hasTrait(held, LFC.id("salted"))) return InteractionResult.PASS;
            if (level instanceof ServerLevel server && !Survival.isRotten(server, held))
            {
                int count = Math.min(held.getCount(), current.getCount());
                ItemStack salted = held.split(count);
                Survival.applyTrait(server, salted, LFC.id("salted"));
                current.shrink(count); data.setChanged();
                if (!player.getInventory().add(salted)) player.drop(salted, false, net.minecraft.util.Prediction.SERVER_ONLY);
                DeviceSounds.vanilla(level, pos, "block.sand.place");
            }
            return InteractionResult.SUCCESS;
        }
        if (!held.is(POWDERS) || (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, held))) return InteractionResult.PASS;
        int move = Math.min(held.getCount(), 16 - current.getCount());
        if (move <= 0) return InteractionResult.PASS;
        if (!level.isClientSide())
        {
            if (current.isEmpty()) data.items.set(0, held.copyWithCount(move)); else current.grow(move);
            held.shrink(move);
            data.setChanged(); DeviceSounds.vanilla(level, pos, "block.sand.place");
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player player, BlockHitResult hit)
    {
        if (!(l.getBlockEntity(p) instanceof Data data) || data.unresolved != null || data.items.getFirst().isEmpty()) return InteractionResult.PASS;
        if (!l.isClientSide())
        {
            ItemStack extracted = data.items.getFirst().split(player.isShiftKeyDown() ? 16 : 1);
            if (!player.getInventory().add(extracted)) player.drop(extracted, false, net.minecraft.util.Prediction.SERVER_ONLY);
            data.setChanged(); DeviceSounds.vanilla(l, p, "block.sand.place");
        }
        return InteractionResult.SUCCESS;
    }
    static final class Data extends BlockEntity
    {
        final NonNullList<ItemStack> items = NonNullList.withSize(1, ItemStack.EMPTY);
        CompoundTag unresolved;
        boolean needsVisual = true;
        void refreshVisual()
        {
            needsVisual = false;
            if (level == null || level.isClientSide()) return;
            ItemStack item = items.getFirst(); BlockState state = getBlockState();
            if (!(state.getBlock() instanceof GlassBowl)) return;
            int powder = powderIndex(item), amount = Math.clamp(item.getCount(), 0, 16);
            if (state.getValue(POWDER) != powder || state.getValue(AMOUNT) != amount)
                level.setBlockAndUpdate(worldPosition, state.setValue(POWDER, powder).setValue(AMOUNT, amount));
        }
        @Override public void setChanged() { super.setChanged(); needsVisual = true; }
        Data(BlockPos p, BlockState s) { super(type, p, s); }
        /** Powder goes in from above and comes out of every other side. */
        net.fabricmc.fabric.api.transfer.v1.storage.Storage<net.fabricmc.fabric.api.transfer.v1.item.ItemVariant> storage(Direction side)
        {
            if (unresolved != null || !(level instanceof ServerLevel)) return null;
            return new net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage()
            {
                @Override protected ItemStack getStack() { return items.getFirst(); }
                @Override protected void setStack(ItemStack stack) { items.set(0, stack); }
                @Override protected int getCapacity(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) { return Math.min(16, super.getCapacity(variant)); }
                @Override protected boolean canInsert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) { return (side == null || side == Direction.UP) && variant.toStack().is(POWDERS); }
                @Override protected boolean canExtract(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) { return side != Direction.UP; }
                @Override protected void onFinalCommit() { Data.this.setChanged(); }
            };
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            unresolved = PotterySavedInventory.load(in, "inventory", items);
        }
        @Override protected void saveAdditional(ValueOutput out)
        { super.saveAdditional(out); if (unresolved != null) out.store("inventory", CompoundTag.CODEC, unresolved); else ContainerHelper.saveAllItems(out, items); }
        @Override public void preRemoveSideEffects(BlockPos p, BlockState s)
        {
            super.preRemoveSideEffects(p,s);
            if (!(level instanceof ServerLevel server)) return;
            if (unresolved != null)
            {
                ItemStack recovery = new ItemStack(LFC.item("ceramic/bowl")); CompoundTag data = new CompoundTag(); data.put("inventory", unresolved.copy());
                recovery.set(DataComponents.BLOCK_ENTITY_DATA, TypedEntityData.of(type, data)); Block.popResource(server, p, recovery);
            }
            else if (!items.getFirst().isEmpty()) Block.popResource(server, p, items.getFirst().copyAndClear());
        }
    }
}
