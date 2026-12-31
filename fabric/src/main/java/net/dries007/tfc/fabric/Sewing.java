/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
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

final class Sewing extends HorizontalDirectionalBlock
{
    static MenuType<SewingMenu> menu;
    static void register(Iterable<String> woods) {
        SewingRecipe.register(); LFC.item("bone_needle",p->new Item(p.durability(64)));
        menu=Registry.register(BuiltInRegistries.MENU,LFC.id("sewing_table"),new MenuType<>((id,inventory)->new SewingMenu(id,inventory,ContainerLevelAccess.NULL),FeatureFlags.VANILLA_SET));
        for(String wood:woods) { Block block=LFC.block("wood/sewing_table/"+wood,Sewing::new); FlammableBlockRegistry.getDefaultInstance().add(block,30,20); }
    }
    private Sewing(Properties p) { super(p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).noOcclusion()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
    private static final VoxelShape SHAPE=Shapes.or(box(2,0,2,14,14,14),box(0,14,0,16,16,16));
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection()); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return SHAPE; }
    @Override protected BlockState rotate(BlockState s,Rotation r) { return s.setValue(FACING,r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s,Mirror m) { return s.setValue(FACING,m.mirror(s.getValue(FACING))); }
    @Override protected MenuProvider getMenuProvider(BlockState state,Level level,BlockPos pos) { return new SimpleMenuProvider((id,inv,player)->new SewingMenu(id,inv,ContainerLevelAccess.create(level,pos)),Component.translatable("tfc.screen.sewing_table")); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) { if(!level.isClientSide()) player.openMenu(getMenuProvider(state,level,pos)); return InteractionResult.SUCCESS; }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) { return useWithoutItem(state,level,pos,player,hit); }
}
