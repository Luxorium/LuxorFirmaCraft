/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.google.gson.Gson;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Pottery
{
    private static final TagKey<Item> KNIVES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));
    private static final Recipes RECIPES = readRecipes();
    private static FirepitAction firepit = (level, pos, player) -> false;

    @FunctionalInterface
    interface FirepitAction
    {
        boolean test(ServerLevel level, BlockPos pos, Player player);
    }

    static void registerFirepit(FirepitAction light)
    {
        firepit = light;
    }

    record Firing(String output, float temperature, float chance) {}
    private record Product(String id, int count) {}
    private record Recipes(List<String> items, Map<String, Firing> firing, Map<String, Product> grinding) {}

    private static Recipes readRecipes()
    {
        try (var reader = new InputStreamReader(Objects.requireNonNull(Pottery.class.getResourceAsStream("/tfc/pottery.json")), StandardCharsets.UTF_8))
        {
            return new Gson().fromJson(reader, Recipes.class);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    static void register()
    {
        LFC.item("straw", Item::new);
        LFC.item("kaolin_clay", Item::new);
        LFC.item("firestarter", p -> new Firestarter(p.durability(8)));
        final Block thatch = LFC.block("thatch", p -> new Block(p.strength(0.6f).sound(BlockSoundSets.GRASS).ignitedByLava()));
        FlammableBlockRegistry.getDefaultInstance().add(thatch, 60, 20);
        for (String color : List.of("white", "pink", "red"))
        {
            LFC.block(color + "_kaolin_clay", p -> new Block(p.strength(0.6f).sound(BlockSoundSets.GRAVEL)));
        }
        for (String path : RECIPES.items)
        {
            LFC.item(path, p -> {
                if (path.equals("ceramic/vessel") || path.endsWith("_glazed_vessel")) return new VesselItem(p.stacksTo(1));
                if (path.endsWith("_mold")) return new MoldItem(p.stacksTo(1));
                if (path.equals("ceramic/jug")) return new PotteryJug(p.stacksTo(1));
                if (path.startsWith("ceramic/large_vessel") || path.equals("crucible") || path.equals("channel") || path.equals("mold_table"))
                    p.useBlockDescriptionPrefix();
                if (path.contains("vessel") || path.equals("ceramic_blowpipe"))
                    p.stacksTo(1);
                return new Item(p);
            });
        }
        PotteryKiln.register();
        PotteryQuern.register();
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            if (player.isCreative() || !(state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS))) return;
            final ItemStack tool = player.getMainHandItem();
            if (tool.is(KNIVES) || tool.is(ItemTags.HOES))
            {
                Block.popResource(level, pos, new ItemStack(LFC.item("straw"), state.is(Blocks.TALL_GRASS) ? 2 : 1));
            }
        });
    }

    static Firing firing(ItemStack stack)
    {
        return stack.isEmpty() ? null : RECIPES.firing.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    static boolean canGrind(ItemStack stack)
    {
        return !stack.isEmpty() && RECIPES.grinding.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    static ItemStack grind(ServerLevel level, ItemStack stack)
    {
        final Product product = RECIPES.grinding.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (product == null || Survival.isRotten(level, stack)) return ItemStack.EMPTY;
        final ItemStack output = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(product.id)).orElseThrow(), product.count);
        return Survival.copyAge(level, stack, output);
    }

    private static final class Firestarter extends Item
    {
        Firestarter(Properties properties)
        {
            super(properties);
        }

        @Override
        public InteractionResult useOn(UseOnContext context)
        {
            if (context.getPlayer() == null) return InteractionResult.PASS;
            context.getPlayer().startUsingItem(context.getHand());
            return InteractionResult.CONSUME;
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity)
        {
            return 72;
        }

        @Override
        public ItemUseAnimation getUseAnimation(ItemStack stack)
        {
            return ItemUseAnimation.BOW;
        }

        @Override
        public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int left)
        {
            if (!(entity instanceof Player player)) return;
            final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
            if (hit.getType() != HitResult.Type.BLOCK) return;
            final BlockPos pos = hit.getBlockPos();
            if (level.isClientSide())
            {
                final Vec3 at = hit.getLocation();
                if (left % 6 == 1) player.playSound(SoundEvents.FLINTANDSTEEL_USE, 0.3f, 0.5f);
                if (left < 48 && level.getRandom().nextFloat() < (48 - left) / 72f)
                    level.addParticle(left < 10 ? ParticleTypes.FLAME : ParticleTypes.SMOKE, at.x(), at.y(), at.z(), 0, 0.1, 0);
            }
            else if (left == 1 && level instanceof ServerLevel server)
            {
                final BlockPos fire = pos.relative(hit.getDirection());
                if (!level.mayInteract(player, pos) || !level.mayInteract(player, fire) || !player.mayUseItemAt(fire, hit.getDirection(), stack)) return;
                stack.hurtAndBreak(1, player, player.getUsedItemHand());
                if (firepit.test(server, pos, player) || (fire.equals(pos.above()) && firepit.test(server, fire, player))) return;
                if (level.getRandom().nextFloat() >= (level.isRainingAt(pos.above()) ? 0.15f : 0.5f)) return;
                if (level.getBlockState(pos).getBlock() instanceof PotteryKiln)
                {
                    PotteryKiln.light(server, pos);
                }
                else if (BaseFireBlock.canBePlacedAt(level, fire, hit.getDirection()))
                {
                    level.setBlock(fire, BaseFireBlock.getState(level, fire), Block.UPDATE_ALL);
                    level.playSound(null, fire, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 1f);
                }
            }
        }
    }
}
