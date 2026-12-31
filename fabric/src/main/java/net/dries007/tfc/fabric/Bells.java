/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;

final class Bells
{
    static final TagKey<Item> HAMMERS=AnvilBlock.HAMMER;
    static BlockEntityType<Data> TYPE;
    static void register()
    {
        Block brass=LFC.block("brass_bell",p -> new Bell(p.mapColor(MapColor.GOLD).requiresCorrectToolForDrops().strength(5f).sound(BlockSoundSets.ANVIL),.6f));
        Block bronze=LFC.block("bronze_bell",p -> new Bell(p.mapColor(MapColor.GOLD).requiresCorrectToolForDrops().strength(5f).sound(BlockSoundSets.ANVIL),.8f));
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("bell"),FabricBlockEntityTypeBuilder.create(Data::new,brass,bronze).build());
        LFC.block("light",GlowLight::new);
        LFC.item("powder/coke",Item::new);
    }
    static final class Bell extends BellBlock
    {
        final float pitch;
        Bell(Properties properties,float pitch) { super(properties); this.pitch=pitch; }
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
        {
            return createTickerHelper(actual,TYPE,level.isClientSide() ? (world,pos,s,data) -> BellBlockEntity.clientTick(world,pos,s,data)
                : (world,pos,s,data) -> BellBlockEntity.serverTick(world,pos,s,data));
        }
        @Override public boolean attemptToRing(Entity entity,Level level,BlockPos pos,Direction direction)
        {
            if(level.isClientSide() || !(level.getBlockEntity(pos) instanceof BellBlockEntity bell)) return false;
            if(direction==null) direction=level.getBlockState(pos).getValue(FACING);
            bell.onHit(direction);
            boolean hard=entity instanceof Player player && player.getMainHandItem().is(HAMMERS);
            level.playSound(null,pos,SoundEvents.BELL_BLOCK,SoundSource.BLOCKS,2f,hard?pitch-.1f:pitch);
            level.gameEvent(entity,GameEvent.BLOCK_CHANGE,pos); return true;
        }
    }
    static final class Data extends BellBlockEntity
    {
        Data(BlockPos pos,BlockState state) { super(pos,state); }
        // Vanilla's BellBlockEntity constructor hardcodes minecraft:bell.
        // Its state validation and persistence must use the TFC bell type.
        @Override public boolean isValidBlockState(BlockState state) { return state.getBlock() instanceof Bell; }
        @Override public BlockEntityType<?> getType() { return TYPE; }
        @Override public Holder<BlockEntityType<?>> typeHolder() { return TYPE.builtInRegistryHolder(); }
    }
    private Bells() {}
}
