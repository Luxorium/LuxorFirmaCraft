/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Scribing extends HorizontalDirectionalBlock
{
    static MenuType<ScribingMenu> menu;
    record Rename(int menuId,String name) implements CustomPacketPayload {
        static final Type<Rename> TYPE=new Type<>(LFC.id("scribing_table"));
        static final StreamCodec<io.netty.buffer.ByteBuf,Rename> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Rename::menuId,ByteBufCodecs.stringUtf8(50),Rename::name,Rename::new);
        @Override public Type<Rename> type() { return TYPE; }
    }
    static void register(Iterable<String> woods) {
        menu=Registry.register(BuiltInRegistries.MENU,LFC.id("scribing_table"),new MenuType<>((id,inv)->new ScribingMenu(id,inv,ContainerLevelAccess.NULL),FeatureFlags.VANILLA_SET));
        PayloadTypeRegistry.serverboundPlay().register(Rename.TYPE,Rename.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Rename.TYPE,(packet,context)->{
            handle(context.player(),packet);
        });
        for(String wood:woods) { Block block=LFC.block("wood/scribing_table/"+wood,Scribing::new); FlammableBlockRegistry.getDefaultInstance().add(block,30,20); }
    }
    static void handle(net.minecraft.server.level.ServerPlayer player, Rename packet)
    {
        if (player.containerMenu instanceof ScribingMenu open && open.containerId == packet.menuId() && open.canRename(player)) open.setName(packet.name());
    }
    private Scribing(Properties p) { super(p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).noOcclusion()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
    private static final VoxelShape BASE=Shapes.or(box(0,12,0,16,16,16),box(1,0,1,4,12,4),box(12,0,1,15,12,4),box(1,0,12,4,12,15),box(12,0,12,15,12,15));
    private static final VoxelShape NS=Shapes.or(BASE,box(12,5,4,14,12,12),box(2,5,4,4,12,12)), EW=Shapes.or(BASE,box(4,5,12,12,12,14),box(4,5,2,12,12,4));
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return s.getValue(FACING).getAxis()==Direction.Axis.Z ? NS : EW; }
    @Override protected BlockState rotate(BlockState s,Rotation r) { return s.setValue(FACING,r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s,Mirror m) { return s.setValue(FACING,m.mirror(s.getValue(FACING))); }
    @Override protected MenuProvider getMenuProvider(BlockState state,Level level,BlockPos pos) { return new SimpleMenuProvider((id,inv,player)->new ScribingMenu(id,inv,ContainerLevelAccess.create(level,pos)),Component.translatable("tfc.screen.scribing_table")); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) { if(!level.isClientSide()) player.openMenu(getMenuProvider(state,level,pos)); return InteractionResult.SUCCESS; }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) { return useWithoutItem(state,level,pos,player,hit); }
}
