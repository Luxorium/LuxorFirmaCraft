/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.mixin.StoneFallingAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

final class StoneFalling extends FallingBlockEntity
{
    private static final TagKey<Block> TOUGHNESS_1 = TagKey.create(Registries.BLOCK, LFC.id("toughness_1"));
    private static final TagKey<Block> TOUGHNESS_2 = TagKey.create(Registries.BLOCK, LFC.id("toughness_2"));
    private static final TagKey<Block> TOUGHNESS_3 = TagKey.create(Registries.BLOCK, LFC.id("toughness_3"));
    private static EntityType<StoneFalling> type;
    private boolean failedBreakCheck;

    StoneFalling(EntityType<? extends FallingBlockEntity> type, Level level) { super(type, level); }

    static void register()
    {
        final ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LFC.id("falling_block"));
        type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
            EntityType.Builder.<StoneFalling>of(StoneFalling::new, MobCategory.MISC).sized(0.98f, 0.98f).clientTrackingRange(10).updateInterval(20).build(key));
    }

    static int toughness(BlockState state)
    {
        if (state.is(Blocks.BEDROCK)) return 4;
        return state.is(TOUGHNESS_3) ? 3 : state.is(TOUGHNESS_2) ? 2 : state.is(TOUGHNESS_1) ? 1 : 0;
    }

    static boolean canFallThrough(BlockGetter level, BlockPos pos, BlockState state, Direction direction, BlockState falling)
    {
        return !state.isFaceSturdy(level, pos, direction.getOpposite()) && toughness(falling) >= toughness(state)
            && state.getDestroySpeed(level, pos) > -1f && !state.is(Blocks.STRUCTURE_VOID);
    }

    static boolean spawn(ServerLevel level, BlockPos pos, BlockState falling, float damage, int maximumDamage, boolean drops)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos) || falling.isAir()) return false;
        final BlockState source = level.getBlockState(pos);
        final BlockEntity sourceEntity = level.getBlockEntity(pos);
        final CompoundTag blockData = sourceEntity != null && source.is(falling.getBlock()) && falling.hasBlockEntity()
            ? sourceEntity.saveWithoutMetadata(level.registryAccess()) : null;
        final StoneFalling entity = new StoneFalling(type, level);
        ((StoneFallingAccessor) (Object) entity).tfc$setFallingState(falling);
        entity.blocksBuilding = true;
        entity.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.xo = entity.getX(); entity.yo = entity.getY(); entity.zo = entity.getZ();
        entity.setStartPos(pos);
        entity.setHurtsEntities(damage, maximumDamage);
        entity.blockData = blockData;
        entity.dropItem = drops;
        // The block entity has moved into the falling entity. Its normal removal
        // callback must not drop inventory that is now also present in blockData.
        BlockState replacement=source.getFluidState().createLegacyBlock();
        int flags=Block.UPDATE_ALL | (blockData!=null ? Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS : 0);
        if (!level.setBlock(pos,replacement,flags)) return false;
        if (level.addFreshEntity(entity)) return true;
        if (level.setBlockAndUpdate(pos, source) && blockData != null)
        {
            final BlockEntity restored = level.getBlockEntity(pos);
            if (restored != null) { restored.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), blockData)); restored.setChanged(); }
        }
        return false;
    }

    @Override public void tick()
    {
        final BlockState falling = getBlockState();
        if (falling.isAir()) { discard(); return; }
        time++;
        applyGravity();
        move(MoverType.SELF, getDeltaMovement());
        applyEffectsFromBlocks();
        handlePortal();
        if (level() instanceof ServerLevel level && (isAlive() || forceTickAfterTeleportToDuplicate))
        {
            final BlockPos pos = blockPosition();
            if ((time > 100 && !level.isInsideBuildHeight(pos)) || time > 600)
            {
                if (level.isInsideBuildHeight(pos) && level.isLoaded(pos)) drop(level, pos, falling);
                discard();
                return;
            }
            if (!level.isLoaded(pos)) return;
            if (!onGround())
            {
                failedBreakCheck = false;
            }
            else
            {
                final boolean onBlock = !level.noBlockCollision(this, getBoundingBox().move(0, -0.01, 0));
                if (onBlock && !failedBreakCheck)
                {
                    if (breakThrough(level, pos, falling) || breakThrough(level, pos.below(), falling))
                    {
                        failedBreakCheck = true;
                        return;
                    }
                }
                final BlockState hit = level.getBlockState(pos);
                setDeltaMovement(getDeltaMovement().multiply(0.7, -0.5, 0.7));
                if (!hit.is(Blocks.MOVING_PISTON))
                {
                    discard();
                    boolean placed = place(level, pos, hit, falling, falling);
                    if (!placed && onBlock)
                    {
                        final BlockPos above = pos.above();
                        if (!level.isInsideBuildHeight(above) || !level.isLoaded(above)) { drop(level, pos, falling); return; }
                        final BlockState hitAbove = level.getBlockState(above);
                        placed = place(level, above, hitAbove, falling, Blocks.BEDROCK.defaultBlockState());
                        if (!placed && canFallThrough(level, above, hitAbove, Direction.DOWN, Blocks.BEDROCK.defaultBlockState())
                            && level.destroyBlock(above, true))
                            placed = place(level, above, level.getBlockState(above), falling, Blocks.BEDROCK.defaultBlockState());
                    }
                    if (!placed) drop(level, pos, falling);
                    if (!placed && falling.getBlock() instanceof Fallable fallable) fallable.onBrokenAfterFall(level, pos, this);
                }
            }
        }
        setDeltaMovement(getDeltaMovement().scale(0.98));
    }

    static boolean isAirOrEmptyFluid(BlockState state)
    {
        return state.isAir() || state.getBlock() == state.getFluidState().getType().defaultFluidState().createLegacyBlock().getBlock();
    }

    private boolean breakThrough(ServerLevel level, BlockPos pos, BlockState falling)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos)) return false;
        final BlockState state = level.getBlockState(pos);
        return !isAirOrEmptyFluid(state) && canFallThrough(level, pos, state, Direction.DOWN, falling) && level.destroyBlock(pos, true);
    }

    private boolean place(ServerLevel level, BlockPos pos, BlockState hit, BlockState falling, BlockState toughnessState)
    {
        if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos) || !level.isLoaded(pos.below())) return false;
        if (!hit.canBeReplaced(new DirectionalPlaceContext(level, pos, Direction.DOWN, ItemStack.EMPTY, Direction.UP)) || !falling.canSurvive(level, pos)
            || canFallThrough(level, pos.below(), level.getBlockState(pos.below()), Direction.DOWN, toughnessState)) return false;
        if (!level.setBlockAndUpdate(pos, falling)) return false;
        if (blockData != null && falling.hasBlockEntity())
        {
            final BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity != null)
            {
                blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), blockData));
                blockEntity.setChanged();
            }
        }
        if (falling.getBlock() instanceof Fallable fallable) fallable.onLand(level, pos, falling, hit, this);
        SoilLandslides.changed(level, pos);
        return true;
    }

    private void drop(ServerLevel level, BlockPos pos, BlockState state)
    {
        if (dropItem && level.getGameRules().get(GameRules.ENTITY_DROPS)) Block.dropResources(state, level, pos);
    }
}
