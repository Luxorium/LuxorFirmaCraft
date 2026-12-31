/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import com.mojang.serialization.Codec;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

final class OreChisel extends Item
{
    private static final TagKey<Item> HAMMER = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    private static final TagKey<Block> CONSUMES_DURABILITY = TagKey.create(Registries.BLOCK, LFC.id("consumes_tool_durability"));
    private static final Codec<Identifier> MODE_CODEC=Codec.STRING.xmap(raw -> {
        Identifier id=Identifier.tryParse(raw.indexOf(':')<0 ? "tfc:"+raw : raw);
        return id==null ? LFC.id("smooth") : id;
    }, Identifier::toString);
    private static final AttachmentType<Identifier> MODE = AttachmentRegistry.create(LFC.id("chisel_mode"), builder ->
        builder.persistent(MODE_CODEC).syncWith(Identifier.STREAM_CODEC,AttachmentSyncPredicate.targetOnly()));

    static void register()
    {
        PayloadTypeRegistry.serverboundPlay().register(Cycle.TYPE, StreamCodec.unit(new Cycle()));
        ServerPlayNetworking.registerGlobalReceiver(Cycle.TYPE, (packet, context) -> cycle(context.player()));
    }

    static ChiselMode mode(Player player)
    { return ChiselMode.REGISTRY.getValue(((AttachmentTarget)player).getAttachedOrElse(MODE,LFC.id("smooth"))); }

    static void cycle(Player player)
    {
        if (!(player.getMainHandItem().getItem() instanceof OreChisel)) return;
        final ChiselMode next=mode(player).next();
        ((AttachmentTarget) player).setAttached(MODE,next.id());
        player.sendOverlayMessage(Component.literal(next.getSerializedName()));
    }

    record Cycle() implements CustomPacketPayload
    {
        static final Type<Cycle> TYPE = new Type<>(LFC.id("cycle_chisel_mode"));
        @Override public Type<Cycle> type() { return TYPE; }
    }

    static void copyForRespawn(Player oldPlayer, Player newPlayer, boolean alive)
    {
        if (!alive) return;
        final Identifier id=((AttachmentTarget)oldPlayer).getAttached(MODE);
        if (id!=null) ((AttachmentTarget)newPlayer).setAttached(MODE,id);
    }

    static void importMode(AttachmentTarget target, String mode)
    {
        if (target.hasAttached(MODE)) return;
        Identifier id=Identifier.tryParse(mode.indexOf(':')<0 ? "tfc:"+mode : mode);
        if(id!=null) target.setAttached(MODE,id);
    }

    OreChisel(Properties properties)
    {
        super(properties);
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity entity)
    {
        if (!level.isClientSide() && (state.is(CONSUMES_DURABILITY) || state.getDestroySpeed(level, pos) != 0f))
        {
            stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
        }
        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel)
        {
            cycle(player);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context)
    {
        final Player player = context.getPlayer();
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        final ItemStack chisel = context.getItemInHand();
        if (player == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.getOffhandItem().is(HAMMER))
        {
            if (level instanceof ServerLevel) player.sendOverlayMessage(Component.literal("Hold a hammer in your off hand"));
            return InteractionResult.PASS;
        }
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), chisel)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        final ChiselMode mode = mode(player);
        final BlockState original = level.getBlockState(pos);
        final StoneRecipe recipe = StoneRecipe.find(server, StoneRecipe.Kind.CHISEL, original, mode.id());
        if (recipe == null || recipe.result().isEmpty())
        {
            player.sendOverlayMessage(Component.translatable("tfc.chisel.no_recipe").append(" · " + mode.getSerializedName()));
            return InteractionResult.PASS;
        }

        BlockState result=mode.modify(original,recipe.result().get(),context);
        if (result == null || !result.canSurvive(level, pos))
        {
            player.sendOverlayMessage(Component.translatable("tfc.chisel.cannot_place"));
            return InteractionResult.FAIL;
        }

        if (StoneConfig.get().chiselCollapses() && original.is(TagKey.create(Registries.BLOCK, LFC.id("can_trigger_collapse"))) && StonePhysics.tryTrigger(server, pos)) return InteractionResult.SUCCESS;
        if (!level.setBlockAndUpdate(pos, result)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) StoneChiseledTrigger.chiseled(serverPlayer, result);

        recipe.itemOutput().ifPresent(extra -> {
            final ItemStack stack = RecipeContext.with(server, player, true, () -> extra.apply(chisel, server));
            if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
        });
        result.getSounds(server).hitSound().ifPresent(sound -> server.playSound(null, pos, sound, SoundSource.BLOCKS, 1f, 1f));
        server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        player.getCooldowns().addCooldown(chisel, 10);
        chisel.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
        return InteractionResult.SUCCESS;
    }

}
