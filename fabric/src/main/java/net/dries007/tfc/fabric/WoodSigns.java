/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.HangingSignItem;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.HangingSignBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.material.MapColor;

final class WoodSigns
{
    static final String[] METALS = {"copper", "bronze", "bismuth_bronze", "black_bronze", "wrought_iron", "steel", "black_steel", "blue_steel", "red_steel"};
    static BlockEntityType<SignData> signType;
    static BlockEntityType<HangingData> hangingType;

    static void register(Iterable<String> species)
    {
        final List<Block> signs = new ArrayList<>(), hanging = new ArrayList<>();
        for (String metal : METALS)
            LFC.block("metal/chain/" + metal, p -> new WoodSignChain(p.mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5,6).sound(BlockSoundSets.CHAIN)));
        for (String name : species)
        {
            final WoodType wood = new WoodType("tfc:" + name, BlockSetType.DEFAULT_WOOD);
            final Block stand = LFC.blockOnly("wood/sign/" + name, p -> new Standing(wood, properties(p, name)));
            final Block wall = LFC.blockOnly("wood/wall_sign/" + name, p -> new Wall(wood, properties(p, name)));
            LFC.item("wood/sign/" + name, p -> new StandingAndWallBlockItem(stand, wall, Direction.DOWN, p.useBlockDescriptionPrefix()));
            signs.add(stand); signs.add(wall);
            FlammableBlockRegistry.getDefaultInstance().add(stand, 5, 20);
            FlammableBlockRegistry.getDefaultInstance().add(wall, 5, 20);
            for (String metal : METALS)
            {
                final String suffix = metal + "/" + name;
                final Block ceiling = LFC.blockOnly("wood/hanging_sign/" + suffix, p -> new Ceiling(wood, properties(p, name)));
                final Block side = LFC.blockOnly("wood/wall_hanging_sign/" + suffix, p -> new WallHanging(wood, properties(p, name)));
                LFC.item("wood/hanging_sign/" + suffix, p -> new HangingSignItem(ceiling, side, p.rarity(Metals.rarity(metal)).useBlockDescriptionPrefix()));
                hanging.add(ceiling); hanging.add(side);
                FlammableBlockRegistry.getDefaultInstance().add(ceiling, 5, 20);
                FlammableBlockRegistry.getDefaultInstance().add(side, 5, 20);
            }
        }
        signType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("sign"),
            FabricBlockEntityTypeBuilder.create(SignData::new, signs.toArray(Block[]::new)).build());
        hangingType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("hanging_sign"),
            FabricBlockEntityTypeBuilder.create(HangingData::new, hanging.toArray(Block[]::new)).build());
    }

    private static Block.Properties properties(Block.Properties p,String name)
    { return p.mapColor(Wood.color(name)).instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASS).noCollision().strength(1).sound(BlockSoundSets.WOOD).ignitedByLava(); }

    private static <T extends BlockEntity> BlockEntityTicker<T> ticker(BlockEntityType<T> type, boolean hanging)
    {
        if (type != (hanging ? hangingType : signType)) return null;
        return (level, pos, state, data) -> SignBlockEntity.tick(level, pos, state, (SignBlockEntity) data);
    }

    static final class SignData extends SignBlockEntity
    {
        SignData(BlockPos pos, BlockState state) { super(signType, pos, state); }
    }

    static final class HangingData extends HangingSignBlockEntity
    {
        HangingData(BlockPos pos, BlockState state) { super(pos, state); }
        @Override public boolean isValidBlockState(BlockState state) { return hangingType != null && hangingType.isValid(state); }
        @Override public BlockEntityType<?> getType() { return hangingType; }
        @Override public net.minecraft.core.Holder<BlockEntityType<?>> typeHolder() { return hangingType.builtInRegistryHolder(); }
    }

    private static final class Standing extends StandingSignBlock
    {
        Standing(WoodType type, Properties p) { super(type,p); registerDefaultState(defaultBlockState().setValue(ROTATION, 0)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SignData(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) { return ticker(type,false); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        { return level.getBlockState(pos.below()).isSolid() || level.getBlockState(pos.below()).getBlock() instanceof StandingSignBlock; }
    }
    private static final class Wall extends WallSignBlock
    {
        Wall(WoodType type, Properties p) { super(type,p); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new SignData(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) { return ticker(type,false); }
    }
    private static final class Ceiling extends CeilingHangingSignBlock
    {
        Ceiling(WoodType type, Properties p) { super(type,p); registerDefaultState(defaultBlockState().setValue(ROTATION, 0)); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HangingData(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) { return ticker(type,true); }
    }
    private static final class WallHanging extends WallHangingSignBlock
    {
        WallHanging(WoodType type, Properties p) { super(type,p); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new HangingData(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) { return ticker(type,true); }
    }
}
