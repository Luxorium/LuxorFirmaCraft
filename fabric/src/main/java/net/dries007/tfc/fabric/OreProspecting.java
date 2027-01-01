/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

final class OreProspecting extends Item
{
    private static final int RADIUS = 12;
    private static final TagKey<Block> PROSPECTABLE = TagKey.create(Registries.BLOCK, LFC.id("prospectable"));
    private static final TagKey<Block> CONSUMES_DURABILITY = TagKey.create(Registries.BLOCK, LFC.id("consumes_tool_durability"));
    private static final Map<Block, Block> REPRESENTATIVES = new IdentityHashMap<>();

    static void register()
    {
        for (String rock : Stone.ROCKS)
        {
            for (String ore : Ores.GRADED)
            {
                final String suffix = ore + "/" + rock;
                final Block normal = LFC.block("ore/normal_" + suffix);
                REPRESENTATIVES.put(LFC.block("ore/poor_" + suffix), normal);
                REPRESENTATIVES.put(LFC.block("ore/rich_" + suffix), normal);
            }
        }
    }

    private final float falseNegativeChance;

    record Result(Component text) implements CustomPacketPayload
    {
        static final Type<Result> TYPE = new Type<>(LFC.id("prospected"));
        static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = ComponentSerialization.STREAM_CODEC.map(Result::new, Result::text);
        @Override public Type<Result> type() { return TYPE; }
    }

    /** New peers receive the result itself so add-ons never need to parse localized chat. */
    record Sample(TFCEvents.Prospect result, Block block) implements CustomPacketPayload
    {
        static final Type<Sample> TYPE = new Type<>(LFC.id("prospect_sample"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sample> CODEC = StreamCodec.composite(
            net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8.map(TFCEvents.Prospect::valueOf, TFCEvents.Prospect::name), Sample::result,
            net.minecraft.network.codec.ByteBufCodecs.registry(Registries.BLOCK), Sample::block, Sample::new);
        @Override public Type<Sample> type() { return TYPE; }

        Component text()
        {
            if (result == TFCEvents.Prospect.NOTHING) return Component.translatable("tfc.tooltip.propick.nothing");
            final String suffix = result == TFCEvents.Prospect.FOUND ? "" : "_" + result.name().toLowerCase(java.util.Locale.ROOT);
            return Component.translatable("tfc.tooltip.propick.found" + suffix,
                Component.translatableWithFallback(block.getDescriptionId() + ".prospected", "%s", block.getName()));
        }
    }

    OreProspecting(Properties properties, int level)
    {
        super(properties);
        falseNegativeChance = 0.3f - Math.clamp(level, 0, 5) * (0.3f / 5f);
    }

    @Override
    public InteractionResult useOn(UseOnContext context)
    {
        if (context.getPlayer() instanceof ServerPlayer player)
        {
            final Level level = context.getLevel();
            final BlockPos pos = context.getClickedPos();
            final BlockState state = level.getBlockState(pos);
            final BlockSoundSet sound = state.getSounds(level);
            sound.hitSound().ifPresent(hit -> level.playSound(null, pos, hit.value(), SoundSource.PLAYERS, sound.volume(), sound.pitch()));
            final ItemStack stack = context.getItemInHand();
            player.getCooldowns().addCooldown(stack, 10);
            stack.hurtAndBreak(1, player, context.getHand());
            final Sample sample = prospect(level, pos, state);
            TFCEvents.PROSPECTED.invoker().after(player, sample.result(), sample.block());
            if (ServerPlayNetworking.canSend(player, Sample.TYPE)) ServerPlayNetworking.send(player, sample);
            else if (ServerPlayNetworking.canSend(player, Result.TYPE)) ServerPlayNetworking.send(player, new Result(sample.text()));
            else player.sendOverlayMessage(sample.text());
        }
        return InteractionResult.SUCCESS;
    }

    private Sample prospect(Level level, BlockPos pos, BlockState state)
    {
        if (state.is(PROSPECTABLE)) return new Sample(TFCEvents.Prospect.FOUND, state.getBlock());
        // Preserve the TFC position hash so repeated samples at one location give the same false negative.
        final long seed = 19827384739241223L ^ pos.getX() * 501125321L ^ pos.getY() * 1136930381L ^ pos.getZ();
        final Random random = new Random((int) (seed * 0x27d4eb2d));
        if (random.nextFloat() < falseNegativeChance) return new Sample(TFCEvents.Prospect.NOTHING, state.getBlock());

        final Object2IntOpenHashMap<Block> samples = scan(level, pos);
        if (samples.isEmpty()) return new Sample(TFCEvents.Prospect.NOTHING, state.getBlock());
        final Block block = new ArrayList<>(samples.keySet()).get(random.nextInt(samples.size()));
        final int count = samples.getInt(block);
        if (count < 10) return new Sample(TFCEvents.Prospect.TRACES, block);
        if (count < 20) return new Sample(TFCEvents.Prospect.SMALL, block);
        if (count < 40) return new Sample(TFCEvents.Prospect.MEDIUM, block);
        if (count < 80) return new Sample(TFCEvents.Prospect.LARGE, block);
        return new Sample(TFCEvents.Prospect.VERY_LARGE, block);
    }

    static Object2IntOpenHashMap<Block> scan(Level level, BlockPos pos)
    {
        final Object2IntOpenHashMap<Block> samples = new Object2IntOpenHashMap<>();
        final int minX = pos.getX() - RADIUS, maxX = pos.getX() + RADIUS;
        final int minY = Math.max(level.getMinY(), pos.getY() - RADIUS), maxY = Math.min(level.getMaxY(), pos.getY() + RADIUS);
        final int minZ = pos.getZ() - RADIUS, maxZ = pos.getZ() + RADIUS;
        // Check each loaded section's palette first. Most sections contain no prospectable blocks.
        for (int x = minX & ~15; x <= maxX; x += 16)
        {
            for (int z = minZ & ~15; z <= maxZ; z += 16)
            {
                final LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) continue;
                final int x0 = Math.max(0, minX - x), x1 = Math.min(15, maxX - x);
                final int z0 = Math.max(0, minZ - z), z1 = Math.min(15, maxZ - z);
                for (int y = minY & ~15; y <= maxY; y += 16)
                {
                    final LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
                    if (!section.maybeHas(state -> state.is(PROSPECTABLE))) continue;
                    final int y0 = Math.max(0, minY - y), y1 = Math.min(15, maxY - y);
                    for (int dy = y0; dy <= y1; dy++)
                    {
                        for (int dz = z0; dz <= z1; dz++)
                        {
                            for (int dx = x0; dx <= x1; dx++)
                            {
                                final BlockState state = section.getBlockState(dx, dy, dz);
                                if (!state.is(PROSPECTABLE)) continue;
                                final Block raw = state.getBlock();
                                samples.addTo(REPRESENTATIVES.getOrDefault(raw, raw), 1);
                            }
                        }
                    }
                }
            }
        }
        return samples;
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

    int accuracy()
    {
        return (int) (100 * (1 - falseNegativeChance));
    }
}
