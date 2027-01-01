/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;

final class PlacementAdapters
{
    static final com.mojang.serialization.Codec<Fluid> FLUID = net.minecraft.resources.Identifier.CODEC.flatXmap(
        id -> net.minecraft.core.registries.BuiltInRegistries.FLUID.getOptional(id)
            .map(com.mojang.serialization.DataResult::success)
            .orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "No such fluid: " + id)),
        value -> {
            final var id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(value);
            return id == null ? com.mojang.serialization.DataResult.error(() -> "Unregistered fluid: " + value)
                : com.mojang.serialization.DataResult.success(id);
        });
    static final TagKey<Block> SNOW_PILE = TagKey.create(Registries.BLOCK, LFC.id("can_be_snow_piled"));
    static final TagKey<Fluid> ANY_INFINITE_WATER = TagKey.create(Registries.FLUID, LFC.id("any_infinite_water"));
    private static final java.util.Map<com.google.gson.JsonObject, net.minecraft.world.level.levelgen.placement.PlacementModifier> PARSED =
        java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    static boolean allows(com.google.gson.JsonObject json, WorldGenLevel level, BlockPos pos, net.minecraft.util.RandomSource random)
    {
        final var modifier = PARSED.computeIfAbsent(json, j -> net.minecraft.world.level.levelgen.placement.PlacementModifier.CODEC
            .parse(com.mojang.serialization.JsonOps.INSTANCE, j).getOrThrow());
        final boolean[] accepted = {false};
        modifier.modify(new net.minecraft.world.level.levelgen.placement.PlacementContext(level,
            level.getLevel().getChunkSource().getGenerator(), java.util.Optional.empty()), random, pos, ignored -> accepted[0] = true);
        return accepted[0];
    }
    static BiomeExtension extension(WorldGenLevel level, BlockPos pos)
    {
        return level.getBiome(pos).unwrapKey().map(key -> TFCBiomes.extensions().getValue(key.identifier()))
            .orElseThrow(() -> new IllegalStateException("Missing TFC biome extension at " + pos));
    }
}
