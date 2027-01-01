/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.references.ItemIds;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.material.WaterFluid;
import net.minecraft.core.BlockPos;

/** Original fluid, fluid block and bucket registry names used by TFC 1.21. */
final class Liquids
{
    record Definition(String name, int color, boolean translucent) {}
    record Entry(Definition definition, Fluid still, Fluid flowing, Block block) {}
    static final List<Definition> DEFINITIONS = List.of(
        new Definition("brine",0xffdcd3c9,true), new Definition("curdled_milk",0xfffffbe8,false),
        new Definition("limewater",0xffb4b4b4,true), new Definition("lye",0xfffeffde,true),
        new Definition("milk_vinegar",0xfffffbe8,false), new Definition("olive_oil",0xff6a7537,true),
        new Definition("olive_oil_water",0xff4a4702,true), new Definition("canola_oil",0xffba8507,true),
        new Definition("canola_oil_water",0xff9f6b07,true), new Definition("tannin",0xff63594e,true),
        new Definition("tallow",0xffede9cf,true), new Definition("vinegar",0xffc7c2aa,true),
        new Definition("beer",0xffc39e37,true), new Definition("cider",0xffb0ae32,true),
        new Definition("rum",0xff6e0123,true), new Definition("sake",0xffb7d9bc,true),
        new Definition("vodka",0xffdcdcdc,true), new Definition("whiskey",0xff583719,true),
        new Definition("corn_whiskey",0xffd9c7b7,true), new Definition("rye_whiskey",0xffc77d51,true),
        new Definition("white_dye",0xfff9fffe,true), new Definition("orange_dye",0xfff9801d,true),
        new Definition("magenta_dye",0xffc74ebd,true), new Definition("light_blue_dye",0xff3ab3da,true),
        new Definition("yellow_dye",0xfffed83d,true), new Definition("lime_dye",0xff80c71f,true),
        new Definition("pink_dye",0xfff38baa,true), new Definition("gray_dye",0xff474f52,true),
        new Definition("light_gray_dye",0xff9d9d97,true), new Definition("cyan_dye",0xff169c9c,true),
        new Definition("purple_dye",0xff8932b8,true), new Definition("blue_dye",0xff3c44aa,true),
        new Definition("brown_dye",0xff835432,true), new Definition("green_dye",0xff5e7c16,true),
        new Definition("red_dye",0xffb02e26,true), new Definition("black_dye",0xff1d1d21,true),
        new Definition("spring_water",0xffffffff,true)
    );
    static final List<Entry> ENTRIES = new ArrayList<>();
    static Fluid MILK;

    static void register()
    {
        for (Definition definition : DEFINITIONS)
        {
            final String name = definition.name();
            final ResourceKey<net.minecraft.world.item.Item> bucket = ResourceKey.create(Registries.ITEM, LFC.id("bucket/" + name));
            final LiquidFluid still = Registry.register(BuiltInRegistries.FLUID, LFC.id(name), new LiquidFluid(name, bucket));
            final LiquidFluid flowing = Registry.register(BuiltInRegistries.FLUID, LFC.id("flowing_" + name), new LiquidFluid(name, bucket));
            final Block block = LFC.blockOnly("fluid/" + name, p -> new LiquidWorldBlock(still, p, name));
            LFC.item("bucket/" + name, p -> new BucketItem(still, p.stacksTo(1).craftRemainder(Items.BUCKET)));
            ENTRIES.add(new Entry(definition, still, flowing, block));
            FluidMixing.pair(still, flowing);
        }
        // NeoForge exposes milk at this ID. Register it only when no other provider has.
        Identifier milkId = Identifier.withDefaultNamespace("milk");
        MILK = BuiltInRegistries.FLUID.getOptional(milkId).orElseGet(() -> Registry.register(BuiltInRegistries.FLUID, milkId, new MilkFluid()));
        FluidStorage.combinedItemApiProvider(Items.MILK_BUCKET).register(LiquidMilkStorage::new);
        FluidStorage.combinedItemApiProvider(Items.BUCKET).register(LiquidEmptyMilkStorage::new);
    }
    static boolean ownsMilk() { return MILK instanceof MilkFluid; }
    private static Fluid.Properties properties(ResourceKey<net.minecraft.world.item.Item> bucket)
    {
        return Fluid.Properties.of().bucketItem(bucket).soundEvent(SoundEvents.BUCKET_FILL)
            .dripParticle(ParticleTypes.DRIPPING_WATER).explosionResistance(100).drag(0.8f)
            .fogType(FogType.WATER).useCameraPositionForFogDetection().fallDistanceMultiplier(0)
            .dripstoneTransferProbability(0.17578125d).pathfindable().supportsBoats()
            .allowSprintingIn().canDrownIn().allowMovingDown().itemEntityMovementMultiplier(0.8d);
    }
    private static final class LiquidFluid extends WaterFluid
    {
        private final String name;
        LiquidFluid(String name, ResourceKey<net.minecraft.world.item.Item> bucket) { super(properties(bucket)); this.name = name; }
        @Override protected boolean canConvertToSource(ServerLevel level) { return name.equals("spring_water") && super.canConvertToSource(level); }
        @Override public BlockState createLegacyBlock(FluidState state) { return LFC.block("fluid/" + name).defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state)); }
    }
    /** Milk exists as a container fluid in NeoForge, not a placeable liquid block. */
    private static final class MilkFluid extends WaterFluid
    {
        MilkFluid() { super(properties(ItemIds.MILK_BUCKET)); }
        @Override protected boolean canConvertToSource(ServerLevel level) { return false; }
        @Override public BlockState createLegacyBlock(FluidState state) { return Blocks.AIR.defaultBlockState(); }
    }
    private static final class LiquidWorldBlock extends LiquidBlock
    {
        private final String name;
        LiquidWorldBlock(LiquidFluid fluid, Properties p, String name) { super(fluid, net.minecraft.world.level.block.state.BlockBehaviour.Properties.ofFullCopy(Blocks.WATER).setId(ResourceKey.create(Registries.BLOCK, LFC.id("fluid/" + name))).noLootTable().overrideDescription("fluid.tfc." + name)); this.name = name; }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource random)
        {
            if (!name.equals("spring_water")) { super.animateTick(state, level, pos, random); return; }
            final double x = pos.getX() + random.nextFloat(), y = pos.getY(), z = pos.getZ() + random.nextFloat();
            if (level.isEmptyBlock(pos.above())) level.addParticle(Particles.STEAM, x, y + 1, z, 0, 0, 0);
            if (random.nextInt(3) == 0) level.addParticle(Particles.BUBBLE, x, y + random.nextFloat(), z, 0, 0.04, 0);
        }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean inside)
        {
            super.entityInside(state, level, pos, entity, effects, inside);
            if (name.equals("spring_water") && !level.isClientSide() && level.getRandom().nextInt(10) == 0 && entity instanceof LivingEntity living && living.getHealth() < living.getMaxHealth()) living.heal(TFCConfig.SERVER.hotWaterHealAmount.get().floatValue());
        }
    }
}
