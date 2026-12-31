/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

final class PeatAndThatch
{
    static final TagKey<Block> THATCH=TagKey.create(Registries.BLOCK,LFC.id("thatch_bed_thatch"));
    static final TagKey<Item> HIDES=TagKey.create(Registries.ITEM,LFC.id("thatch_bed_hides"));
    static BlockEntityType<ThatchBed.Data> BED_TYPE;
    static void register()
    {
        LFC.block("peat",p -> new Block(p.mapColor(MapColor.TERRACOTTA_BLACK).strength(3f).sound(TFCSounds.PEAT)));
        LFC.block("peat_grass",p -> new PeatGrass(p.mapColor(MapColor.GRASS).strength(3f).sound(TFCSounds.PEAT).randomTicks()));
        final Block bed=LFC.block("thatch_bed",p -> new ThatchBed(p.mapColor(MapColor.SAND).strength(.6f,.4f).sound(TFCSounds.THATCH).pushReaction(PushReaction.POPPED).noLootTable()));
        BED_TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("thatch_bed"),FabricBlockEntityTypeBuilder.create(ThatchBed.Data::new,bed).build());
        ServerLifecycleEvents.SERVER_STARTING.register(server -> ThatchBedConfig.load());
        UseBlockCallback.EVENT.register((player,level,hand,hit) -> {
            var held=player.getItemInHand(hand); if(!held.is(HIDES)) return InteractionResult.PASS;
            if(level.isClientSide()) return InteractionResult.CONSUME;
            if(!player.mayBuild()) return InteractionResult.CONSUME;
            final BlockPos foot=hit.getBlockPos(); final var footState=level.getBlockState(foot); if(!footState.is(THATCH)) return InteractionResult.CONSUME;
            Direction facing=player.getDirection();
            for(Direction direction:new Direction[]{facing,facing.getClockWise(),facing.getOpposite(),facing.getCounterClockWise()})
            {
                BlockPos head=foot.relative(direction); var headState=level.getBlockState(head);
                if(!headState.is(THATCH) || player.blockPosition().equals(foot) || player.blockPosition().equals(head)) continue;
                var state=bed.defaultBlockState().setValue(ThatchBed.FACING,direction);
                if(!level.setBlock(foot,state.setValue(ThatchBed.PART,BedPart.FOOT),18)) return InteractionResult.CONSUME;
                if(!level.setBlock(head,state.setValue(ThatchBed.PART,BedPart.HEAD),18)) {level.setBlock(foot,footState,18); return InteractionResult.CONSUME;}
                if(level.getBlockEntity(head) instanceof ThatchBed.Data data) data.initialize(headState,footState,held.split(1));
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.CONSUME;
        });
    }
    private PeatAndThatch() {}
}
