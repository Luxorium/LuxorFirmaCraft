/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** TFC's salt-water ice and its break-on-fall behavior. */
public final class SeaIce extends IceBlock
{
    private static final TagKey<EntityType<?>> COLD_SPAWNS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("spawns_on_cold_blocks"));

    public static void register()
    {
        LFC.block("sea_ice", ignored -> new SeaIce(BlockBehaviour.Properties.ofFullCopy(Blocks.ICE)
            .setId(ResourceKey.create(Registries.BLOCK, LFC.id("sea_ice")))
            .isValidSpawn((state, level, pos, entity) -> entity.builtInRegistryHolder().is(COLD_SPAWNS))));
    }

    private SeaIce(Properties properties)
    {
        super(properties);
    }

    @Override
    public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance)
    {
        if (fallDistance <= 5)
        {
            super.fallOn(level, state, pos, entity, fallDistance);
            return;
        }
        melt(state, level, pos);
        level.addDestroyBlockEffect(pos, state);
        level.playSound(null, pos, SoundEvents.GLASS.breakSound().orElseThrow().value(), SoundSource.BLOCKS,
            1f + level.getRandom().nextFloat(), level.getRandom().nextFloat() + 0.7f + 0.3f);
        for (BlockPos test : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 0, 1)))
        {
            if (level.getBlockState(test).getBlock() instanceof SeaIce)
            {
                melt(state, level, test);
                level.addDestroyBlockEffect(test, state);
            }
        }
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity entity, ItemStack stack)
    {
        super.playerDestroy(level, player, pos, state, entity, stack);
        if (EnchantmentHelper.hasTag(stack, EnchantmentTags.PREVENTS_ICE_MELTING))
        {
            if (level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos))
                level.removeBlock(pos, false);
            else
            {
                final BlockState below = level.getBlockState(pos.below());
                if (below.isSolid() || below.liquid()) level.setBlockAndUpdate(pos, RiverWater.SALT_BLOCK.defaultBlockState());
            }
        }
    }

    @Override
    protected void melt(BlockState state, Level level, BlockPos pos)
    {
        if (level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos))
            level.removeBlock(pos, false);
        else
        {
            level.setBlockAndUpdate(pos, RiverWater.SALT_BLOCK.defaultBlockState());
            level.neighborChanged(pos, RiverWater.SALT_BLOCK, null);
        }
    }
}
