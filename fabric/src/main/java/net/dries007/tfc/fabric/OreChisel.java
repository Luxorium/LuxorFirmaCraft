/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

final class OreChisel extends Item
{
    private static final TagKey<Item> HAMMER = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    private static final TagKey<Block> CONSUMES_DURABILITY = TagKey.create(Registries.BLOCK, LFC.id("consumes_tool_durability"));
    private static final AttachmentType<Mode> MODE = AttachmentRegistry.create(LFC.id("chisel_mode"), builder ->
        builder.persistent(StringRepresentable.fromEnum(Mode::values)).copyOnDeath());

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
            final AttachmentTarget target = (AttachmentTarget) player;
            final Mode next = target.getAttachedOrElse(MODE, Mode.SMOOTH).next();
            target.setAttached(MODE, next);
            player.sendOverlayMessage(Component.literal("Chisel mode · " + next.label));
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
        if (player.isShiftKeyDown()) return use(level, player, context.getHand());
        if (!player.getOffhandItem().is(HAMMER))
        {
            if (level instanceof ServerLevel) player.sendOverlayMessage(Component.literal("Hold a hammer in your off hand"));
            return InteractionResult.PASS;
        }
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), chisel)) return InteractionResult.FAIL;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;

        final Mode mode = ((AttachmentTarget) player).getAttachedOrElse(MODE, Mode.SMOOTH);
        final Block output = mode.recipes.get(level.getBlockState(pos).getBlock());
        if (output == null)
        {
            player.sendOverlayMessage(Component.translatable("tfc.chisel.no_recipe").append(" · " + mode.label));
            return InteractionResult.PASS;
        }

        // Place in the clicked block itself so stairs connect at the correct position.
        final BlockState result = mode == Mode.SMOOTH ? output.defaultBlockState() : output.getStateForPlacement(new BlockPlaceContext(context)
        {
            @Override
            public BlockPos getClickedPos()
            {
                return pos;
            }
        });
        if (result == null || !result.canSurvive(level, pos) || !level.setBlockAndUpdate(pos, result))
        {
            player.sendOverlayMessage(Component.translatable("tfc.chisel.cannot_place"));
            return InteractionResult.FAIL;
        }

        if (output instanceof SlabBlock)
        {
            player.getInventory().placeItemBackInInventory(new ItemStack(output), Prediction.SERVER_ONLY);
        }
        result.getSounds(server).hitSound().ifPresent(sound -> server.playSound(null, pos, sound, SoundSource.BLOCKS, 1f, 1f));
        server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        player.getCooldowns().addCooldown(chisel, 10);
        chisel.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
        return InteractionResult.SUCCESS;
    }

    private enum Mode implements StringRepresentable
    {
        SMOOTH("smooth", "Smooth"),
        SLAB("slab", "Slab"),
        STAIR("stair", "Stairs");

        static
        {
            for (String rock : Stone.ROCKS)
            {
                final Block smooth = LFC.block("rock/smooth/" + rock);
                SMOOTH.recipes.put(LFC.block("rock/raw/" + rock), smooth);
                SMOOTH.recipes.put(LFC.block("rock/hardened/" + rock), smooth);
                SMOOTH.recipes.put(LFC.block("rock/bricks/" + rock), LFC.block("rock/chiseled/" + rock));
                for (String form : List.of("raw", "smooth", "cobble", "bricks", "cracked_bricks", "mossy_cobble", "mossy_bricks"))
                {
                    final String path = "rock/" + form + "/" + rock;
                    SLAB.recipes.put(LFC.block(path), LFC.block(path + "_slab"));
                    STAIR.recipes.put(LFC.block(path), LFC.block(path + "_stairs"));
                }
            }
        }

        private final Map<Block, Block> recipes = new IdentityHashMap<>();
        private final String id;
        private final String label;

        Mode(String id, String label)
        {
            this.id = id;
            this.label = label;
        }

        @Override
        public String getSerializedName()
        {
            return id;
        }

        Mode next()
        {
            return switch (this)
            {
                case SMOOTH -> SLAB;
                case SLAB -> STAIR;
                case STAIR -> SMOOTH;
            };
        }
    }
}
