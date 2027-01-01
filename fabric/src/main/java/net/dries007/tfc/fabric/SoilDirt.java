/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;

class SoilDirt extends StoneSlide
{
    private static final long MUD_WATER = FluidConstants.BUCKET / 10;
    private static final TagKey<Fluid> FRESH = TagKey.create(Registries.FLUID, LFC.id("any_fresh_water")), SALT = TagKey.create(Registries.FLUID, LFC.id("salt_water"));
    private static final TagKey<Item> HOE = TagKey.create(Registries.ITEM, LFC.id("tools/hoe")), COMMON_HOE = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hoe"));

    private static boolean hoe(ItemStack stack) { return stack.is(ItemTags.HOES) || stack.is(HOE) || stack.is(COMMON_HOE); }

    private final String variant;

    SoilDirt(Properties properties, String variant)
    {
        super(properties);
        this.variant = variant;
    }

    static InteractionResult transform(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit, String variant, boolean dirt)
    {
        if (hit.getDirection() == Direction.DOWN) return InteractionResult.TRY_WITH_EMPTY_HAND;
        final boolean till = TFCConfig.server(level).enableFarmlandCreation.get() && hoe(stack);
        final boolean flatten = stack.is(ItemTags.SHOVELS) || stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "tools/shovel")));
        if (!till && (!flatten || !TFCConfig.server(level).enableGrassPathCreation.get())) return InteractionResult.TRY_WITH_EMPTY_HAND;
        // Bare dirt can be tilled under water, which is how flooded farmland is made.
        final BlockState above = level.getBlockState(pos.above());
        if (!above.isAir() && !(till && dirt && KelpColumns.emptyFluid(above))) return InteractionResult.TRY_WITH_EMPTY_HAND;
        final Block target = BuiltInRegistries.BLOCK.getOptional(LFC.id((till ? "farmland/" : "grass_path/") + variant)).orElse(null);
        if (target == null) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide())
        {
            if (!level.setBlockAndUpdate(pos, target.defaultBlockState())) return InteractionResult.FAIL;
            level.playSound(null, pos, till ? SoundEvents.HOE_TILL : SoundEvents.SHOVEL_FLATTEN, SoundSource.BLOCKS, 1f, 1f);
            stack.hurtAndBreak(1, player, hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        final InteractionResult mud = mud(level, pos, player, hand, variant);
        return mud != null ? mud : transform(stack, level, pos, player, hand, hit, variant, true);
    }

    /** Turns the block to mud with 100 mB of fresh or salt water from the held container, or returns null. */
    static InteractionResult mud(Level level, BlockPos pos, Player player, InteractionHand hand, String variant)
    {
        if (!TFCConfig.server(level).enableDirtToMudCreation.get()) return null;
        final var storage = ContainerItemContext.forPlayerInteraction(player, hand).find(FluidStorage.ITEM);
        if (storage == null) return null;
        try (Transaction tx = Transaction.openOuter())
        {
            boolean drained = false;
            for (var view : storage)
            {
                final var fluid = view.getResource();
                if (fluid.isBlank() || !fluid.getFluid().builtInRegistryHolder().is(FRESH) && !fluid.getFluid().builtInRegistryHolder().is(SALT)) continue;
                drained = storage.extract(fluid, MUD_WATER, tx) == MUD_WATER;
                break;
            }
            if (!drained) return null;
            if (level instanceof ServerLevel server)
            {
                if (!server.setBlockAndUpdate(pos, LFC.block("mud/" + variant).defaultBlockState())) return InteractionResult.FAIL;
                tx.commit();
                server.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1f, 1f);
                for (int i = 0; i < 5; i++)
                    server.sendParticles(ParticleTypes.SPLASH, pos.getX() + server.getRandom().nextDouble(), pos.getY() + 1, pos.getZ() + server.getRandom().nextDouble(), 1, 0, 0, 0, 1);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** Rooted dirt, which a hoe turns back to dirt. */
    static final class Rooted extends Block
    {
        private final String variant;

        Rooted(Properties properties, String variant)
        {
            super(properties);
            this.variant = variant;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            final InteractionResult mud = mud(level, pos, player, hand, variant);
            if (mud != null) return mud;
            if (!hoe(stack) || !TFCConfig.server(level).enableRootedDirtToDirtCreation.get()) return InteractionResult.TRY_WITH_EMPTY_HAND;
            if (!level.isClientSide())
            {
                if (!level.setBlockAndUpdate(pos, LFC.block("dirt/" + variant).defaultBlockState())) return InteractionResult.FAIL;
                level.playSound(null, pos, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 1f, 1f);
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS;
        }
    }
}
