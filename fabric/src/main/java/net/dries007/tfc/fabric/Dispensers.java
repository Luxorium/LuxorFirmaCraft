/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * TFC's dispenser behaviors. The game now keeps behaviors as data, so each one is a registered type and
 * {@code data/tfc/dispense_behavior} holds the lists that the items point at. Data packs and other mods can reuse both.
 */
final class Dispensers
{
    private static boolean lighting = true;

    static void register()
    {
        type("transfer_fluid", TransferFluid.CODEC);
        type("equip_chest", EquipChest.CODEC);
        type("place_chest_minecart", PlaceChestCart.CODEC);
        type("start_fire", StartFire.CODEC);
        type("place_handstone", PlaceHandstone.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> lighting = readLighting());

        DefaultItemComponentEvents.MODIFY.register(context -> {
            // Fluid and fish buckets empty like vanilla ones and leave an iron bucket behind.
            for (Item item : BuiltInRegistries.ITEM)
                if (item instanceof BucketItem && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(LFC.MOD_ID)) set(context, item, DispenseBehaviorIds.FILLED_BUCKET);
            for (String name : new String[] {"metal/bucket/blue_steel", "metal/bucket/red_steel", "wooden_bucket", "ceramic/jug",
                "silica_glass_bottle", "hematitic_glass_bottle", "olivine_glass_bottle", "volcanic_glass_bottle"}) set(context, LFC.item(name), key("fluid_container"));
            for (String wood : WoodVehicles.BOATS.keySet())
            {
                set(context, LFC.item("wood/chest/" + wood), key("chest"));
                set(context, LFC.item("wood/chest_minecart/" + wood), key("chest_minecart"));
            }
            set(context, LFC.item("handstone"), key("handstone"));
            set(context, Items.FLINT_AND_STEEL, key("flint_and_steel"));
            set(context, Items.EGG, DispenseBehaviorIds.DEFAULT); // Eggs are food here, not projectiles
        });
    }

    private static void type(String name, MapCodec<? extends DispenseBehavior> codec) { Registry.register(BuiltInRegistries.DISPENSE_BEHAVIOR_TYPE, LFC.id(name), codec); }
    private static ResourceKey<List<DispenseBehavior>> key(String name) { return ResourceKey.create(Registries.DISPENSE_BEHAVIOR, LFC.id(name)); }
    private static void set(DefaultItemComponentEvents.ModifyContext context, Item item, ResourceKey<List<DispenseBehavior>> key)
    {
        context.modify(item, (builder, lookup, self) -> builder.set(DataComponents.DISPENSE_BEHAVIOR, lookup.lookupOrThrow(Registries.DISPENSE_BEHAVIOR).getOrThrow(key)));
    }
    private static Direction facing(BlockSource source) { return source.state().getValue(DispenserBlock.FACING); }
    private static BlockPos target(BlockSource source) { return source.pos().relative(facing(source)); }

    private static boolean readLighting()
    {
        final var path = FabricLoader.getInstance().getConfigDir().resolve("tfc-dispensers.properties");
        final Properties values = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) Files.writeString(path, "# If true, dispensers can light TFC devices. Restart the server after editing.\ndispenserEnableLighting=true\n", StandardCharsets.UTF_8);
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { values.load(reader); }
        }
        catch (IOException | IllegalArgumentException e) { LFC.LOGGER.warn("Could not read {}; using defaults", path, e); }
        return !values.getProperty("dispenserEnableLighting", "true").trim().equalsIgnoreCase("false");
    }

    /** Fills an empty container from the block in front, or empties a full one into it. */
    record TransferFluid() implements DispenseBehavior
    {
        static final MapCodec<TransferFluid> CODEC = MapCodec.unit(new TransferFluid());
        @Override public MapCodec<TransferFluid> codec() { return CODEC; }
        @Override public DispenseResult execute(BlockSource source, ItemStack stack)
        {
            final Held held = new Held(stack.copyWithCount(1));
            final Storage<FluidVariant> item = ContainerItemContext.ofSingleSlot(held).find(FluidStorage.ITEM);
            if (item == null || !transfer(source.level(), target(source), held, item)) return DispenseResult.success(stack);
            return DispenseBehavior.consumeWithRemainder(source, stack, held.stack);
        }
        private static boolean transfer(ServerLevel level, BlockPos pos, Held held, Storage<FluidVariant> item)
        {
            final BlockState state = level.getBlockState(pos);
            final var content = PotteryJug.content(held.stack);
            if (content.blocked()) return false;
            final TFCBuckets.Bucket bucket = held.stack.getItem() instanceof TFCBuckets.Bucket b ? b : null;
            if (content.amount() == 0)
            {
                if (state.getFluidState().isSource() && state.getBlock() instanceof BucketPickup pickup) try (Transaction tx = Transaction.openOuter())
                {
                    final FluidVariant fluid = FluidVariant.of(state.getFluidState().getType());
                    // As when used by hand, a small container still takes the whole source.
                    if (item.insert(fluid, FluidConstants.BUCKET, tx) > 0 && !pickup.pickupBlock(null, level, pos, state).isEmpty())
                    {
                        tx.commit();
                        level.playSound(null, pos, FluidVariantAttributes.getFillSound(fluid), SoundSource.BLOCKS, 1f, 1f);
                        return true;
                    }
                }
            }
            else if (bucket != null && empty(level, pos, state, content.variant(), content.amount(), bucket.sources(), item)) return true;

            final Storage<FluidVariant> block = level.getBlockEntity(pos) == null ? null : FluidStorage.SIDED.find(level, pos, null); // From any side, as in TFC
            if (block == null) return false;
            final FluidVariant held0 = content.variant();
            if (content.amount() > 0 && StorageUtil.move(item, block, v -> true, Long.MAX_VALUE, null) > 0)
            {
                level.playSound(null, pos, FluidVariantAttributes.getEmptySound(held0), SoundSource.BLOCKS, 1f, 1f);
                return true;
            }
            if (StorageUtil.move(block, item, v -> true, Long.MAX_VALUE, null) <= 0) return false;
            level.playSound(null, pos, FluidVariantAttributes.getFillSound(PotteryJug.content(held.stack).variant()), SoundSource.BLOCKS, 1f, 1f);
            return true;
        }
        private static boolean empty(ServerLevel level, BlockPos pos, BlockState state, FluidVariant variant, long amount, boolean sources, Storage<FluidVariant> item)
        {
            final Fluid fluid = variant.getFluid();
            final boolean container = state.getBlock() instanceof LiquidBlockContainer c && c.canPlaceLiquid(null, level, pos, state, fluid.defaultFluidState());
            if (!(state.isAir() || state.canBeReplaced(fluid) || container && sources)) return false;
            final boolean whole = amount >= FluidConstants.BUCKET;
            final boolean vapor = level.environmentAttributes().getValue(net.minecraft.world.attribute.EnvironmentAttributes.WATER_EVAPORATES, pos) && fluid.defaultFluidState().is(FluidTags.WATER);
            if (!vapor && container && whole && !sources) return false;
            final BlockState placed;
            if (sources && whole) placed = fluid.defaultFluidState().createLegacyBlock();
            else if (state.getFluidState().getType() == fluid) placed = state; // Never thin out a source of the same fluid
            else if (fluid instanceof FlowingFluid flowing) placed = flowing.getFlowing(1).createLegacyBlock();
            else if (vapor) placed = state;
            else return false;
            try (Transaction tx = Transaction.openOuter())
            {
                if (item.extract(variant, amount, tx) != amount) return false;
                if (vapor)
                {
                    level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 2.6f + (level.getRandom().nextFloat() - level.getRandom().nextFloat()) * 0.8f);
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0);
                    tx.commit();
                    return true;
                }
                if (container && whole) { if (!((LiquidBlockContainer) state.getBlock()).placeLiquid(level, pos, state, fluid.defaultFluidState())) return false; }
                else if (placed != state && (state.getBlock() != placed.getBlock() || placed.getFluidState().isSource()))
                {
                    if (state.canBeReplaced(fluid) && !state.liquid()) level.destroyBlock(pos, true);
                    level.setBlock(pos, placed, 3);
                }
                tx.commit();
            }
            level.playSound(null, pos, FluidVariantAttributes.getEmptySound(variant), SoundSource.BLOCKS, 1f, 1f);
            return true;
        }
    }
    private static final class Held extends SingleStackStorage
    {
        ItemStack stack;
        Held(ItemStack stack) { this.stack = stack; }
        @Override protected ItemStack getStack() { return stack; }
        @Override protected void setStack(ItemStack stack) { this.stack = stack; }
    }

    /** Puts any TFC wood chest on a tame donkey or mule. */
    record EquipChest() implements DispenseBehavior
    {
        static final MapCodec<EquipChest> CODEC = MapCodec.unit(new EquipChest());
        @Override public MapCodec<EquipChest> codec() { return CODEC; }
        @Override public DispenseResult execute(BlockSource source, ItemStack stack)
        {
            for (AbstractChestedHorse horse : source.level().getEntitiesOfClass(AbstractChestedHorse.class, new AABB(target(source)), h -> h.isAlive() && !h.hasChest() && h.isTamed()))
            {
                final var slot = horse.getSlot(499);
                // The animal keeps the stack it is given, so it gets its own.
                if (slot == null || !slot.set(stack.copyWithCount(1))) continue;
                stack.shrink(1);
                return DispenseResult.success(stack);
            }
            return DispenseResult.failure();
        }
    }

    record PlaceChestCart() implements DispenseBehavior
    {
        static final MapCodec<PlaceChestCart> CODEC = MapCodec.unit(new PlaceChestCart());
        @Override public MapCodec<PlaceChestCart> codec() { return CODEC; }
        private static boolean slope(BlockState rail) { return rail.getBlock() instanceof BaseRailBlock block && ((RailShape) rail.getValue(block.getShapeProperty())).isSlope(); }
        @Override public DispenseResult execute(BlockSource source, ItemStack stack)
        {
            if (!(stack.getItem() instanceof WoodVehicles.CartItem item)) return DispenseResult.failure();
            final ServerLevel level = source.level();
            final Direction facing = facing(source);
            final BlockPos pos = target(source);
            final BlockState front = level.getBlockState(pos), below = level.getBlockState(pos.below());
            final double offset;
            if (front.is(BlockTags.RAILS)) offset = slope(front) ? 0.6 : 0.1;
            else if (front.isAir() && below.is(BlockTags.RAILS)) offset = facing != Direction.DOWN && slope(below) ? -0.4 : -0.9;
            else return DispenseResult.failure();
            final Vec3 center = source.center();
            return item.spawn(level, stack, center.x + facing.getStepX() * 1.125, Math.floor(center.y) + facing.getStepY() + offset, center.z + facing.getStepZ() * 1.125)
                ? DispenseResult.success(stack) : DispenseResult.failure();
        }
    }

    /** Lights TFC devices. The behavior listed after it handles everything that flint and steel lights in vanilla. */
    record StartFire() implements DispenseBehavior
    {
        static final MapCodec<StartFire> CODEC = MapCodec.unit(new StartFire());
        @Override public MapCodec<StartFire> codec() { return CODEC; }
        @Override public DispenseResult execute(BlockSource source, ItemStack stack)
        {
            if (!lighting || !FiremakingTargets.start(source.level(), target(source), facing(source).getOpposite(), null, true, 1f)) return DispenseResult.failure();
            stack.hurtAndBreak(1, source.level(), null, item -> {});
            return DispenseResult.success(stack);
        }
    }

    record PlaceHandstone() implements DispenseBehavior
    {
        static final MapCodec<PlaceHandstone> CODEC = MapCodec.unit(new PlaceHandstone());
        @Override public MapCodec<PlaceHandstone> codec() { return CODEC; }
        @Override public DispenseResult execute(BlockSource source, ItemStack stack)
        {
            // A handstone that does not fit stays in the dispenser.
            if (source.level().getBlockEntity(target(source)) instanceof PotteryQuern.QuernEntity quern) quern.acceptHandstone(stack);
            return DispenseResult.success(stack);
        }
    }

    private Dispensers() {}
}
