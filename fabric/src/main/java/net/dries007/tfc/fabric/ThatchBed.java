/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ThatchBed extends BedBlock implements EntityBlock
{
    private static final VoxelShape SHAPE=Block.box(0,0,0,16,9,16);
    ThatchBed(Properties p) { super(DyeColor.YELLOW,p); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return state.getValue(PART)==BedPart.HEAD ? new Data(pos,state) : null; }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return SHAPE; }
    @Override public void fallOn(Level level,BlockState state,BlockPos pos,net.minecraft.world.entity.Entity entity,double distance)
    {
        // The game counts landing particles from the fall distance; feathers use the same count.
        if (level instanceof ServerLevel server && distance>3) server.sendParticles(Particles.FEATHER,entity.getX(),Math.max(entity.getY()+.1f,pos.getY()+.6f),entity.getZ(),
            (int)(150*Math.min(.2+(distance-3)/15,2.5)),0,0,0,.15f);
        super.fallOn(level,state,pos,entity,distance);
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState state,boolean includeData)
    {
        BlockPos head=state.getValue(PART)==BedPart.FOOT?pos.relative(state.getValue(FACING)):pos;
        return level.getBlockEntity(head) instanceof Data data ? data.top.getFirst().copy() : ItemStack.EMPTY;
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity entity,ItemStack stack)
    {
        super.setPlacedBy(level,pos,state,entity,stack);
        if(level.getBlockEntity(pos.relative(state.getValue(FACING))) instanceof Data data)
        {
            var saved=stack.get(DataComponents.BLOCK_ENTITY_DATA);
            if(saved!=null && saved.type()==PeatAndThatch.BED_TYPE)
                data.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,level.registryAccess(),saved.copyTagWithoutId()));
            else data.initialize(LFC.block("thatch").defaultBlockState(),LFC.block("thatch").defaultBlockState(),new ItemStack(LFC.item("large_raw_hide")));
        }
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return useWithoutItem(state,level,pos,player,hit); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if(level.isClientSide()) return InteractionResult.SUCCESS;
        final BlockPos head=state.getValue(PART)==BedPart.FOOT ? pos.relative(state.getValue(FACING)) : pos;
        final BlockState actual=level.getBlockState(head); if(!(actual.getBlock() instanceof ThatchBed)) return InteractionResult.CONSUME;
        if(!getBedRule(level,head).canSetSpawn(level))
        {
            level.removeBlock(head,false);
            final BlockPos other=head.relative(actual.getValue(FACING).getOpposite());
            if(level.getBlockState(other).is(this)) level.removeBlock(other,false);
            level.explode(null,level.damageSources().badRespawnPointExplosion(net.minecraft.world.phys.Vec3.atCenterOf(head)),null,
                head.getX()+.5,head.getY()+.5,head.getZ()+.5,7f,true,Level.ExplosionInteraction.BLOCK);
            return InteractionResult.SUCCESS;
        }
        // Vanilla handles occupied beds and the configured sleeping path.
        if(actual.getValue(OCCUPIED)) return super.useWithoutItem(state,level,pos,player,hit);
        if(!(player instanceof ServerPlayer server)) return InteractionResult.CONSUME;
        var config=ThatchBedConfig.get();
        if(config.storm() && level.isThundering()) { player.sendOverlayMessage(Component.translatable("tfc.thatch_bed.thundering")); return InteractionResult.SUCCESS; }
        if(!config.sleep())
        {
            if(config.spawn()) server.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(level.dimension(),head,0,0),false),false);
            player.sendOverlayMessage(Component.translatable(config.spawn()?"tfc.thatch_bed.use_no_sleep_spawn":"tfc.thatch_bed.use_no_sleep_no_spawn"));
            return InteractionResult.SUCCESS;
        }
        final var old=server.getRespawnConfig(); final InteractionResult result=super.useWithoutItem(state,level,pos,player,hit);
        if(server.isSleeping())
        {
            if(!config.spawn()) server.setRespawnPosition(old,false);
            player.sendOverlayMessage(Component.translatable(config.spawn()?"tfc.thatch_bed.use_sleep_spawn":"tfc.thatch_bed.use_sleep_no_spawn"));
        }
        return result;
    }

    static final class Data extends BlockEntity
    {
        final NonNullList<ItemStack> top=NonNullList.withSize(1,ItemStack.EMPTY);
        BlockState head=Blocks.AIR.defaultBlockState(),foot=Blocks.AIR.defaultBlockState();
        CompoundTag rawHead,rawFoot,unresolvedInventory;
        Data(BlockPos pos,BlockState state) { super(PeatAndThatch.BED_TYPE,pos,state); }
        void initialize(BlockState head,BlockState foot,ItemStack cover)
        { this.head=head; this.foot=foot; top.set(0,cover); rawHead=rawFoot=unresolvedInventory=null; setChanged(); }
        private BlockState readState(ValueInput in,String key,boolean headSide)
        {
            CompoundTag raw=in.read(key,CompoundTag.CODEC).orElse(null);
            if(raw==null) return Blocks.AIR.defaultBlockState();
            Identifier id=Identifier.tryParse(raw.getStringOr("Name","minecraft:air"));
            if(id==null || !BuiltInRegistries.BLOCK.containsKey(id)) { if(headSide) rawHead=raw; else rawFoot=raw; return Blocks.AIR.defaultBlockState(); }
            return NbtUtils.readBlockState(in.lookup().lookupOrThrow(Registries.BLOCK),raw);
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); rawHead=rawFoot=null;
            head=readState(in,"HeadBlockState",true); foot=readState(in,"FootBlockState",false);
            unresolvedInventory=PotterySavedInventory.load(in,"inventory",top);
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            out.store("HeadBlockState",CompoundTag.CODEC,rawHead!=null?rawHead:NbtUtils.writeBlockState(head));
            out.store("FootBlockState",CompoundTag.CODEC,rawFoot!=null?rawFoot:NbtUtils.writeBlockState(foot));
            if(unresolvedInventory!=null) out.store("inventory",CompoundTag.CODEC,unresolvedInventory);
            else ContainerHelper.saveAllItems(out.child("inventory"),top);
        }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        {
            super.preRemoveSideEffects(pos,state); if(!(level instanceof ServerLevel server)) return;
            if(rawHead!=null || rawFoot!=null || unresolvedInventory!=null)
            {
                ItemStack recovery=new ItemStack(LFC.item("thatch_bed"));
                recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(PeatAndThatch.BED_TYPE,saveCustomOnly(server.registryAccess())));
                Block.popResource(server,pos,recovery); return;
            }
            if(!top.getFirst().isEmpty()) Block.popResource(server,pos,top.getFirst().copyAndClear());
            Block.dropResources(head,server,pos); Block.dropResources(foot,server,pos);
        }
    }
}
