/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;

/** Original registry IDs for molten metal fluids and their blocks and buckets. */
final class PotteryMetalFluids
{
    record Entry(String name, Fluid still, Fluid flowing, Block block) {}
    static final List<Entry> ENTRIES = new ArrayList<>();

    static void register()
    {
        for (String name : Metals.names().stream().sorted().toList())
        {
            final var bucket = ResourceKey.create(Registries.ITEM, LFC.id("bucket/metal/" + name));
            final MoltenFluid still = Registry.register(BuiltInRegistries.FLUID, LFC.id("metal/" + name), new MoltenFluid(name, bucket));
            final MoltenFluid flowing = Registry.register(BuiltInRegistries.FLUID, LFC.id("metal/flowing_" + name), new MoltenFluid(name, bucket));
            final String blockPath = "fluid/metal/" + name;
            final Block block = LFC.blockOnly(blockPath, p -> new LiquidBlock(still,
                BlockBehaviour.Properties.ofFullCopy(Blocks.LAVA).setId(ResourceKey.create(Registries.BLOCK, LFC.id(blockPath)))
                    .noLootTable().overrideDescription("fluid.tfc.metal." + name)));
            LFC.item("bucket/metal/" + name, p -> new BucketItem(still, p.stacksTo(1).craftRemainder(Items.BUCKET)));
            ENTRIES.add(new Entry(name, still, flowing, block));
        }
    }

    private static final class MoltenFluid extends LavaFluid
    {
        private final String name;
        MoltenFluid(String name, ResourceKey<net.minecraft.world.item.Item> bucket)
        {
            super(Fluid.Properties.of().bucketItem(bucket).soundEvent(SoundEvents.BUCKET_FILL_LAVA)
                .dripParticle(ParticleTypes.DRIPPING_LAVA).explosionResistance(100));
            this.name = name;
        }
        @Override protected boolean canConvertToSource(ServerLevel level) { return false; }
        @Override public BlockState createLegacyBlock(FluidState state)
        {
            return LFC.block("fluid/metal/" + name).defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
        }
    }
}
