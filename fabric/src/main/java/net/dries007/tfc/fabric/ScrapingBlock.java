/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ScrapingBlock extends Block implements EntityBlock {
    static final BooleanProperty WAXED = BooleanProperty.create("waxed");
    static final TagKey<Block> SURFACE = TagKey.create(Registries.BLOCK,LFC.id("scraping_surface"));
    static final TagKey<Item> WAXES = TagKey.create(Registries.ITEM,LFC.id("scraping_waxes"));
    static final TagKey<Item> KNIFE = TagKey.create(Registries.ITEM,Identifier.parse("c:tools/knife"));
    static BlockEntityType<Data> TYPE;
    static void register() {
        ScrapingRecipe.register();
        Block block=LFC.blockOnly("scraping",ScrapingBlock::new);
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("scraping"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
        UseBlockCallback.EVENT.register((player,level,hand,hit)-> {
            if (!(level instanceof ServerLevel server) || player.isSpectator() || !player.mayBuild() || hit.getDirection()!=Direction.UP) return InteractionResult.PASS;
            BlockPos pos=hit.getBlockPos(), above=pos.above(); ItemStack stack=player.getItemInHand(hand);
            if (!level.getBlockState(pos).is(SURFACE) || !level.getBlockState(above).isAir() || !server.mayInteract(player,pos) || !server.mayInteract(player,above)) return InteractionResult.PASS;
            ScrapingRecipe recipe=ScrapingRecipe.find(stack,server); if (recipe==null) return InteractionResult.PASS;
            if (!server.setBlockAndUpdate(above,block.defaultBlockState())) return InteractionResult.FAIL;
            if (!(server.getBlockEntity(above) instanceof Data data)) { server.removeBlock(above,false); return InteractionResult.FAIL; }
            data.items.set(0,stack.split(1)); data.inputTexture=recipe.inputTexture(); data.outputTexture=recipe.outputTexture(); data.changed();
            return InteractionResult.SUCCESS;
        });
    }
    ScrapingBlock(Properties p) { super(p.strength(.2f).sound(BlockSoundSets.STEM).noOcclusion().noLootTable()); registerDefaultState(defaultBlockState().setValue(WAXED,false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(WAXED); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos,state); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return box(0,0,0,16,1,16); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos otherPos,BlockState other,RandomSource random) {
        return direction==Direction.DOWN && !other.is(SURFACE) && !(level.getBlockEntity(pos) instanceof Data data && data.unresolved!=null) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof Data data && data.unresolved!=null ? 0f : super.getDestroyProgress(state,player,level,pos);
    }
    @Override protected void onExplosionHit(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.world.level.Explosion explosion, java.util.function.BiConsumer<ItemStack, BlockPos> drop) {
        if (!(level.getBlockEntity(pos) instanceof Data data && data.unresolved!=null)) super.onExplosionHit(state,level,pos,explosion,drop);
    }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level world,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if (!(world instanceof ServerLevel level) || !(world.getBlockEntity(pos) instanceof Data data)) return InteractionResult.SUCCESS;
        if (data.unresolved!=null || !player.mayBuild()) return InteractionResult.FAIL;
        if (!state.getValue(WAXED) && held.is(WAXES)) {
            if (!player.isCreative()) held.shrink(1);
            level.setBlockAndUpdate(pos,state.setValue(WAXED,true)); return InteractionResult.SUCCESS;
        }
        if (state.getValue(WAXED)) {
            DyeColor color=held.get(net.minecraft.core.component.DataComponents.DYE);
            if (color==null || data.color2>=0) return InteractionResult.PASS;
            if (data.color1<0) data.color1=color.getId(); else data.color2=color.getId();
            if (!player.isCreative()) held.shrink(1); data.changed(); return InteractionResult.SUCCESS;
        }
        if (!held.is(KNIFE) || data.positions == (short)-1) return InteractionResult.PASS;
        var ray=player.getLookAngle(); var point=hit.getLocation().subtract(pos.getX(),pos.getY(),pos.getZ());
        if (Math.abs(ray.y)>1e-6) point=point.subtract(ray.scale(point.y/ray.y));
        int x=Math.clamp((int)(point.x*4),0,3), z=Math.clamp((int)(point.z*4),0,3);
        int bit=1<<(x+4*z); if ((data.positions&bit)!=0) return InteractionResult.FAIL;
        data.positions=(short)(data.positions|bit); held.hurtAndBreak(1,player,hand);
        if (data.positions == (short)-1) {
            ItemStack stack=data.items.get(0); ScrapingRecipe recipe=ScrapingRecipe.find(stack,level);
            if (recipe!=null) {
                ItemStack extra=recipe.extra().map(out->out.apply(stack,level)).orElse(ItemStack.EMPTY);
                if (!extra.isEmpty()) Block.popResource(level,pos,extra);
                data.items.set(0,recipe.assemble(new ScrapingRecipe.Input(stack,level)));
            }
        }
        data.changed(); return InteractionResult.SUCCESS;
    }
    static final class Data extends BlockEntity {
        final NonNullList<ItemStack> items=NonNullList.withSize(1,ItemStack.EMPTY);
        CompoundTag unresolved; short positions; Identifier inputTexture,outputTexture; int color1=-1,color2=-1;
        Data(BlockPos p,BlockState s) { super(TYPE,p,s); }
        void changed() { setChanged(); if (level!=null) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_ALL); }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider lookup) { return saveCustomOnly(lookup); }
        @Override protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in); unresolved=PotterySavedInventory.load(in,"inventory",items);
            positions=(short)in.getShortOr("positions",(short)0); inputTexture=Identifier.tryParse(in.getStringOr("inputTexture","")); outputTexture=Identifier.tryParse(in.getStringOr("outputTexture",""));
            color1=in.getIntOr("color1",-1); color2=in.getIntOr("color2",-1);
        }
        @Override protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            if (unresolved!=null) out.store("inventory",CompoundTag.CODEC,unresolved);
            else { var inventory=out.child("inventory"); inventory.putInt("Size",1); ContainerHelper.saveAllItems(inventory,items); }
            out.putShort("positions",positions); if (inputTexture!=null) out.putString("inputTexture",inputTexture.toString()); if (outputTexture!=null) out.putString("outputTexture",outputTexture.toString());
            if (color1>=0) out.putInt("color1",color1); if (color2>=0) out.putInt("color2",color2);
        }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state) {
            super.preRemoveSideEffects(pos,state); if (level instanceof ServerLevel && unresolved==null && !items.get(0).isEmpty()) Block.popResource(level,pos,items.get(0).copyAndClear());
        }
    }
}
