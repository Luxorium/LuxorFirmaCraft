/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.*;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

final class CastingChannel extends BaseEntityBlock
{
    static final BooleanProperty METAL=BooleanProperty.create("with_metal"), TRIGGERED=BlockStateProperties.TRIGGERED;
    static BlockEntityType<Data> TYPE;
    static void register()
    {
        Block block=LFC.block("channel",CastingChannel::new);
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("channel"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
    }
    CastingChannel(Properties p)
    {
        super(p.strength(3));
        BlockState s=defaultBlockState().setValue(METAL,false).setValue(TRIGGERED,false);
        for(Direction d:Direction.values()) if(d!=Direction.UP) s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),false);
        registerDefaultState(s);
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        // The block entity always drops a single recovery item for unreadable saves.
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unknown != null)
            return List.of();
        return super.getDrops(state, params);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(PipeBlock.NORTH,PipeBlock.EAST,PipeBlock.SOUTH,PipeBlock.WEST,PipeBlock.DOWN,TRIGGERED,METAL); }
    private static boolean connectable(Block b) { return b instanceof CastingChannel || b instanceof MoldTable || b instanceof Crucible; }
    private BlockState connections(LevelReader l,BlockPos p,BlockState s)
    {
        for(Direction d:Direction.values()) if(d!=Direction.UP)
        {
            boolean found=false; int max=d==Direction.DOWN?127:1;
            for(int i=1;i<=max;i++) { BlockPos q=p.relative(d,i); if(!l.hasChunkAt(q))break; BlockState next=l.getBlockState(q); if(connectable(next.getBlock())){found=true;break;} if(!next.isAir())break; }
            s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),found);
        }
        return s;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return connections(c.getLevel(),c.getClickedPos(),defaultBlockState());}
    @Override protected BlockState updateShape(BlockState s,LevelReader l,ScheduledTickAccess t,BlockPos p,Direction d,BlockPos n,BlockState neighbor,RandomSource r){return connections(l,p,s);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c)
    {
        VoxelShape shape=box(5,0,5,11,5,11);
        if(s.getValue(PipeBlock.NORTH))shape=Shapes.or(shape,box(5,0,0,11,5,5));
        if(s.getValue(PipeBlock.SOUTH))shape=Shapes.or(shape,box(5,0,11,11,5,16));
        if(s.getValue(PipeBlock.WEST))shape=Shapes.or(shape,box(0,0,5,5,5,11));
        if(s.getValue(PipeBlock.EAST))shape=Shapes.or(shape,box(11,0,5,16,5,11)); return shape;
    }
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new Data(p,s);}
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit){if(l instanceof ServerLevel server) activate(server,p);return InteractionResult.SUCCESS;}
    @Override protected InteractionResult useItemOn(ItemStack item,BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){if(l instanceof ServerLevel server) activate(server,p);return InteractionResult.SUCCESS;}
    @Override protected void neighborChanged(BlockState s,Level l,BlockPos p,Block source,net.minecraft.world.level.redstone.Orientation orientation,boolean moved)
    {
        if(!(l instanceof ServerLevel server))return; boolean powered=l.hasNeighborSignal(p)||l.hasNeighborSignal(p.above());
        if(powered!=s.getValue(TRIGGERED)){ if(powered)activate(server,p); BlockState current=l.getBlockState(p); if(current.getBlock()==this)l.setBlock(p,current.setValue(TRIGGERED,powered),Block.UPDATE_ALL); }
    }
    private static List<BlockPos> adjacent(ServerLevel l,BlockPos p)
    {
        List<BlockPos> found=new ArrayList<>();
        for(Direction d:Direction.values()) if(d!=Direction.UP)
        {
            int max=d==Direction.DOWN?127:1;
            for(int i=1;i<=max;i++) { BlockPos q=p.relative(d,i); if(!l.hasChunkAt(q))break; BlockState s=l.getBlockState(q); if(s.getBlock() instanceof CastingChannel || s.getBlock() instanceof MoldTable){found.add(q);break;} if(!s.isAir())break; }
        }
        return found;
    }
    static void activate(ServerLevel level,BlockPos root)
    {
        if(!(level.getBlockEntity(root) instanceof Data first) || !first.canAttach())return;
        CrucibleData source=null;
        for (Direction d : Direction.Plane.HORIZONTAL)
        {
            final BlockPos neighbor = root.relative(d);
            if (level.hasChunkAt(neighbor) && level.getBlockEntity(neighbor) instanceof CrucibleData crucible
                && crucible.ready() && crucible.isMolten() && crucible.storage(Direction.NORTH) != null)
            {
                source = crucible;
                break;
            }
        }
        if(source==null)return;
        String metal=source.alloy.result(level); var id=MetalAlloy.fluidId(metal); if(id==null)return;
        final BlockPos sourcePos=source.getBlockPos();
        Map<BlockPos,BlockPos> previous=new HashMap<>(); ArrayDeque<BlockPos> queue=new ArrayDeque<>();
        previous.put(root,sourcePos);queue.add(root);
        Map<BlockPos,List<BlockPos>> paths=new LinkedHashMap<>();
        while(!queue.isEmpty() && previous.size()<=4096)
        {
            BlockPos current=queue.removeFirst();
            for(BlockPos next:adjacent(level,current))
            {
                if(previous.containsKey(next))continue;
                if(level.getBlockEntity(next) instanceof Data c && c.canAttach()) { previous.put(next,current); queue.add(next); }
                else if(level.getBlockEntity(next) instanceof MoldTable.Data m && m.source==null && m.pendingFlow==null && m.unresolved.isEmpty() && m.items.get(1).isEmpty()
                    && !Casting.fill(m.items.get(0),metal,1,source.temperature(),level).isEmpty())
                {
                    ArrayList<BlockPos> path=new ArrayList<>(); for(BlockPos x=current;!x.equals(sourcePos);x=previous.get(x)) path.add(x);
                    Collections.reverse(path); paths.putIfAbsent(next,List.copyOf(path));
                }
            }
        }
        for(var entry:paths.entrySet())
        {
            if(!(level.getBlockEntity(entry.getKey()) instanceof MoldTable.Data mold) || mold.source!=null)continue;
            BlockPos parent=sourcePos;
            for(BlockPos pos:entry.getValue())
            {
                Data data=(Data)level.getBlockEntity(pos); data.attach(parent,id.toString()); parent=pos;
            }
            mold.source=sourcePos; mold.route=entry.getValue(); mold.fluid=id.toString(); mold.changed();
        }
    }
    /** Restore the original TFC upstream links after all participating chunks load. */
    static void restore(ServerLevel l,MoldTable.Data table)
    {
        CompoundTag raw=table.pendingFlow; if(raw==null || !raw.contains("sourcePosition"))return;
        BlockPos source=BlockPos.of(raw.getLongOr("sourcePosition",0));
        int ordinal=raw.getIntOr("flowSource",99), distance=raw.getIntOr("flowSourceDistance",1);
        String fluid=raw.getStringOr("fluid","");
        if(ordinal<0 || ordinal>=Direction.values().length || distance<1 || distance>127 || net.minecraft.resources.Identifier.tryParse(fluid)==null || !l.hasChunkAt(source))return;
        BlockPos cursor=table.getBlockPos().relative(Direction.values()[ordinal],distance);
        ArrayList<BlockPos> reversed=new ArrayList<>(); HashSet<BlockPos> seen=new HashSet<>();
        while(!cursor.equals(source) && reversed.size()<4096)
        {
            if(!l.hasChunkAt(cursor) || !seen.add(cursor) || !(l.getBlockEntity(cursor) instanceof Data channel) || !channel.hasFlow())return;
            reversed.add(cursor); cursor=channel.parent;
        }
        if(!cursor.equals(source) || !(l.getBlockEntity(source) instanceof CrucibleData))return;
        Collections.reverse(reversed);
        if(!validRoute(l,source,reversed,table.getBlockPos()))return;
        table.source=source;table.route=List.copyOf(reversed);table.fluid=fluid;table.pendingFlow=null;table.changed();
    }
    static boolean validRoute(ServerLevel l,BlockPos source,List<BlockPos> path,BlockPos target)
    {
        BlockPos prior=source;
        for(BlockPos p:path) { if(!l.hasChunkAt(p) || !(l.getBlockEntity(p) instanceof Data d) || !d.hasFlow() || !prior.equals(d.parent) || !clear(l,prior,p)) return false; prior=p; }
        return !path.isEmpty() && clear(l,prior,target);
    }
    private static boolean clear(ServerLevel l,BlockPos from,BlockPos to)
    {
        int dx=to.getX()-from.getX(),dy=to.getY()-from.getY(),dz=to.getZ()-from.getZ();
        if(dy==0) return Math.abs(dx)+Math.abs(dz)==1;
        if(dx!=0||dz!=0||dy>=0||dy< -127)return false;
        for(int i=1;i< -dy;i++) if(!l.getBlockState(from.below(i)).isAir())return false; return true;
    }
    static void damage(ServerLevel level,BlockPos source,List<BlockPos> route,BlockPos target)
    {
        BlockPos previous=source;
        java.util.List<BlockPos> nodes=new ArrayList<>(route); nodes.add(target);
        for(BlockPos node:nodes)
        {
            int drop=previous.getY()-node.getY();
            if(drop>1)
            {
                var box=new net.minecraft.world.phys.AABB(node.getX()+.375,node.getY()+.25,node.getZ()+.375,
                    node.getX()+.625,node.getY()+drop-1,node.getZ()+.625);
                level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box).forEach(net.minecraft.world.entity.Entity::lavaHurt);
            }
            previous=node;
        }
    }
    static void release(ServerLevel l,List<BlockPos> route)
    { for(BlockPos p:route) if(l.hasChunkAt(p) && l.getBlockEntity(p) instanceof Data d) d.release(); }
    static final class Data extends BlockEntity
    {
        BlockPos parent; int links; String fluid=""; CompoundTag unknown;
        Data(BlockPos p,BlockState s){super(TYPE,p,s);}
        boolean hasFlow(){return parent!=null && links>0 && unknown==null;}
        boolean canAttach(){return links==0 && parent==null && unknown==null;}
        void attach(BlockPos parent,String fluid){this.parent=parent;this.fluid=fluid;links++;sync();}
        void release(){if(links>0)--links;if(links==0)parent=null;sync();}
        void sync(){setChanged();if(level instanceof ServerLevel l){BlockState s=getBlockState().setValue(METAL,hasFlow());l.setBlock(worldPosition,s,Block.UPDATE_ALL);l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_ALL);}}
        @Override public void preRemoveSideEffects(BlockPos p,BlockState s)
        {
            super.preRemoveSideEffects(p,s);
            if (!(level instanceof ServerLevel) || unknown == null) return;
            ItemStack item=new ItemStack(LFC.item("channel"));
            CompoundTag raw = new CompoundTag();
            raw.put("lfcUnknownFlow", unknown.copy());
            item.set(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA, net.minecraft.world.item.component.TypedEntityData.of(TYPE, raw));
            Block.popResource(level,p,item);
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider p){return saveCustomOnly(p);}
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); parent=null;links=Math.max(0,in.getIntOr("numFlowsOut",0));fluid=in.getStringOr("texture",""); unknown=in.read("lfcUnknownFlow",CompoundTag.CODEC).orElse(null);
            int direction=in.getIntOr("flowSource",99),distance=in.getIntOr("flowSourceDistance",1);
            if(direction>=0 && direction<Direction.values().length && distance>=1 && distance<=127) parent=worldPosition.relative(Direction.values()[direction],distance);
            else if(direction!=99 || links>0){unknown=new CompoundTag();unknown.putInt("flowSource",direction);unknown.putInt("flowSourceDistance",distance);unknown.putInt("numFlowsOut",links);unknown.putString("texture",fluid);}
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out); out.putInt("numFlowsOut",links);out.putString("texture",fluid);
            if(parent==null) {out.putInt("flowSource",99);out.putInt("flowSourceDistance",1);}
            else {int dx=parent.getX()-worldPosition.getX(),dy=parent.getY()-worldPosition.getY(),dz=parent.getZ()-worldPosition.getZ();int n=Math.abs(dx)+Math.abs(dy)+Math.abs(dz);Direction d=dy>0?Direction.UP:dy<0?Direction.DOWN:dx>0?Direction.EAST:dx<0?Direction.WEST:dz>0?Direction.SOUTH:dz<0?Direction.NORTH:null;out.putInt("flowSource",d==null?99:d.ordinal());out.putInt("flowSourceDistance",n);}
            if(unknown!=null)out.store("lfcUnknownFlow",CompoundTag.CODEC,unknown);
        }
    }
}
