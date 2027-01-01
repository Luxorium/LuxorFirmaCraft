/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

final class GroundFruit extends Block implements EntityBlock
{
    private static BlockEntityType<Data> type;
    private final String rotten;
    private GroundFruit(Properties p, String rotten)
    {
        super(p.strength(1).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED));
        this.rotten = rotten;
    }
    static void register()
    {
        for (String kind : List.of("pumpkin", "melon"))
        {
            LFC.blockOnly("rotten_" + kind, p -> new Rotten(p.mapColor(kind.equals("melon") ? MapColor.COLOR_GREEN : MapColor.COLOR_ORANGE).strength(1).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED)));
        }
        final Block pumpkin = LFC.block("pumpkin", p -> new GroundFruit(p.mapColor(MapColor.COLOR_ORANGE), "rotten_pumpkin"));
        final Block melon = LFC.block("melon", p -> new GroundFruit(p.mapColor(MapColor.COLOR_GREEN), "rotten_melon"));
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("decaying"), FabricBlockEntityTypeBuilder.create(Data::new, pumpkin, melon).build());
    }
    @Override protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        final TagKey<Item> knife = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));
        final TagKey<Item> shear = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/shear"));
        if (!rotten.equals("rotten_pumpkin") || !(held.is(knife) || held.is(shear))) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && server.mayInteract(player, pos) && level.getBlockEntity(pos) instanceof Data data && data.raw == null && !data.stack.isEmpty())
        {
            final SurvivalFood.Profile profile = SurvivalFood.profile(data.stack);
            final SurvivalFood food = data.stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED);
            if (profile != null && food.remaining(profile, CalendarSystem.playerTicks(server)) <= 0) return InteractionResult.SUCCESS;
            final Direction face = hit.getDirection();
            final Direction facing = face.getAxis() == Direction.Axis.Y ? player.getDirection().getOpposite() : face;
            data.stack = ItemStack.EMPTY;
            level.playSound(null, pos, SoundEvents.PUMPKIN_CARVE, SoundSource.BLOCKS, 1f, 1f);
            level.setBlock(pos, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, facing), 11);
            held.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? net.minecraft.world.entity.EquipmentSlot.MAINHAND : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
            level.gameEvent(player, GameEvent.SHEAR, pos);
            player.awardStat(Stats.ITEM_USED.get(held.getItem()));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context)
    {
        final SurvivalFood.Profile profile = SurvivalFood.profile(context.getItemInHand());
        final SurvivalFood food = context.getItemInHand().getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED);
        final Long now = context.getLevel() instanceof ServerLevel server ? (Long) CalendarSystem.playerTicks(server)
            : context.getPlayer() == null ? null : CalendarSystem.snapshot(context.getPlayer()).map(s -> s.playerTicks()).orElse(null);
        return profile != null && now != null && food.remaining(profile, now) <= 0 ? LFC.block(rotten).defaultBlockState() : defaultBlockState();
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Data(pos,state); }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity entity, ItemStack stack)
    {
        if (level.getBlockEntity(pos) instanceof Data data) { data.stack = stack.copyWithCount(1); data.raw = null; data.setChanged(); }
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> entityType)
    {
        if (level.isClientSide() || entityType != type) return null;
        return (l,p,s,e) -> {
            if (!(l instanceof ServerLevel server) || !(e instanceof Data data) || l.getGameTime() % 20 != 0 || data.raw != null) return;
            if (data.stack.isEmpty()) { l.setBlockAndUpdate(p,LFC.block(rotten).defaultBlockState()); return; }
            final SurvivalFood.Profile profile = SurvivalFood.profile(data.stack);
            if (profile == null) return;
            final long now = CalendarSystem.playerTicks(server);
            SurvivalFood.date(data.stack,now);
            final SurvivalFood food = data.stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED);
            if (food.remaining(profile,now) <= 0) l.setBlockAndUpdate(p,LFC.block(rotten).defaultBlockState());
            else data.setChanged();
        };
    }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        final BlockEntity blockEntity = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (blockEntity instanceof Data data)
            params.withDynamicDrop(LFC.id("decaying"), sink -> { if (!data.stack.isEmpty()) sink.accept(data.stack.copy()); });
        return super.getDrops(state,params);
    }
    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
    {
        if (player.isCreative() && level.getBlockEntity(pos) instanceof Data data) data.stack = ItemStack.EMPTY;
        return super.playerWillDestroy(level,pos,state,player);
    }
    private static final class Rotten extends Block
    {
        Rotten(Properties properties) { super(properties); }
        @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
        {
            final List<ItemStack> drops = super.getDrops(state, params);
            for (ItemStack drop : drops) drop.set(SurvivalFood.TYPE, new SurvivalFood(SurvivalFood.ROTTEN));
            return drops;
        }
    }
    static final class Data extends BlockEntity
    {
        private ItemStack stack = ItemStack.EMPTY;
        private CompoundTag raw;
        Data(BlockPos pos, BlockState state) { super(type,pos,state); }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in);
            final CompoundTag original = in.read("item", CompoundTag.CODEC).orElse(null);
            stack = in.read("item", ItemStack.CODEC).orElse(ItemStack.EMPTY);
            raw = stack.isEmpty() ? original : null;
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out);
            if (raw != null) out.store("item",CompoundTag.CODEC,raw);
            else if (!stack.isEmpty()) out.store("item",ItemStack.CODEC,stack);
        }
    }
}
