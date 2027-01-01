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
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Pottery
{
    private static final net.minecraft.sounds.SoundEvent FIRESTARTER_SOUND = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(LFC.id("item.firestarter.use"));
    private static final TagKey<Item> KNIVES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));
    private static final Recipes RECIPES = readRecipes();
    enum FirepitResult { PASS, FAILED, SUCCESS }
    private static FirepitAction firepit = (level, pos, player, chance) -> FirepitResult.PASS;

    @FunctionalInterface
    interface FirepitAction
    {
        FirepitResult test(ServerLevel level, BlockPos pos, Player player, float baseChance);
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
        net.minecraft.core.Registry.register(BuiltInRegistries.SOUND_EVENT, FIRESTARTER_SOUND.location(), FIRESTARTER_SOUND);
        PotteryLegacyComponents.register();
        PotteryJug.registerComponent();
        PotteryLargeVessel.register();
        CastingChannel.register();
        MoldTable.register();
        GlassBowl.register();
        LFC.item("straw", Item::new);
        LFC.item("kaolin_clay", Item::new);
        LFC.item("firestarter", p -> new Firestarter(p.durability(8)));
        final Block thatch = LFC.block("thatch", Thatch::new);
        FlammableBlockRegistry.getDefaultInstance().add(thatch, 100, 50);
        LFC.block("white_kaolin_clay", p -> new Block(p.mapColor(MapColor.TERRACOTTA_WHITE).strength(5f).sound(BlockSoundSets.GRAVEL)));
        LFC.block("pink_kaolin_clay", p -> new Block(p.mapColor(MapColor.COLOR_PINK).strength(4.5f).sound(BlockSoundSets.GRAVEL)));
        LFC.block("red_kaolin_clay", p -> new Block(p.mapColor(MapColor.COLOR_RED).strength(4f).sound(BlockSoundSets.GRAVEL)));
        for (String path : RECIPES.items)
        {
            if (path.equals("channel") || path.equals("mold_table") || path.equals("ceramic/bowl") || path.equals("crucible") || path.equals("ceramic/large_vessel") || path.startsWith("ceramic/large_vessel/")) continue;
            LFC.item(path, p -> {
                if (path.equals("ceramic/vessel") || path.endsWith("_glazed_vessel")) return new VesselItem(p.stacksTo(1));
                if (path.equals("ceramic_blowpipe")) return new BlowpipeItem(p.stacksTo(1), false);
                if (firedMold(path)) return new MoldItem(p);
                if (path.equals("ceramic/jug")) return new PotteryJug(p.stacksTo(1));
                if (path.equals("ceramic/unfired_vessel") || path.equals("ceramic/unfired_large_vessel")) p.stacksTo(1);
                return new Item(p);
            });
        }
        PotteryJug.registerStorage();
        for (String path : RECIPES.items)
            if (path.equals("ceramic/vessel") || path.endsWith("_glazed_vessel") || firedMold(path))
                PotteryMetalStorage.registerItem(LFC.item(path));
        for (String path : RECIPES.items)
            if (path.equals("ceramic/vessel") || path.endsWith("_glazed_vessel"))
                net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.ITEM.registerForItems(
                    (stack, context) -> new PotteryVesselStorage(context, stack.getItem()), LFC.item(path));
        PotteryKiln.register();
        PotteryPlacedItem.register();
        PotteryQuernRecipe.register();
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

    private static boolean firedMold(String path)
    {
        return path.endsWith("_mold") && !path.startsWith("ceramic/unfired_");
    }

    static Firing firing(ItemStack stack)
    {
        return stack.isEmpty() ? null : RECIPES.firing.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
    }

    static boolean canGrind(ServerLevel level, ItemStack stack)
    {
        return !stack.isEmpty() && level.recipeAccess().getRecipeFor(PotteryQuernRecipe.TYPE, new PotteryQuernRecipe.Input(stack), level).isPresent();
    }

    static ItemStack grind(ServerLevel level, ItemStack stack)
    {
        final PotteryQuernRecipe.Input input = new PotteryQuernRecipe.Input(stack);
        return level.recipeAccess().getRecipeFor(PotteryQuernRecipe.TYPE, input, level)
            .map(recipe -> recipe.value().assemble(level, input)).orElse(ItemStack.EMPTY);
    }

    static java.util.function.BooleanSupplier vrActive = () -> false;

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
            return vrActive.getAsBoolean() ? ItemUseAnimation.NONE : ItemUseAnimation.BOW;
        }

        @Override
        public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int left)
        {
            if (!(entity instanceof Player player)) return;
            final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
            if (left == 1 && level instanceof ServerLevel && !player.isCreative())
            {
                final boolean hadItem = !stack.isEmpty();
                stack.hurtAndBreak(1, player, player.getUsedItemHand());
                if (hadItem && stack.isEmpty() && !player.getOffhandItem().isEmpty())
                    player.getCooldowns().addCooldown(player.getOffhandItem(), 20);
            }
            if (hit.getType() != HitResult.Type.BLOCK) return;
            final BlockPos pos = hit.getBlockPos();
            if (level.isClientSide())
            {
                final Vec3 at = hit.getLocation();
                final int elapsed = getUseDuration(stack, player) - left;
                final double progress = elapsed / (double) getUseDuration(stack, player);
                if (elapsed % 3 == 1) player.playSound(FIRESTARTER_SOUND, 0.5f, 0.05f);
                if (level.getRandom().nextFloat() + 0.3 < progress)
                    level.addParticle(ParticleTypes.SMOKE, at.x(), at.y(), at.z(), 0, 0.1, 0);
                if (left < 10 && level.getRandom().nextFloat() + 0.3 < progress)
                    level.addParticle(ParticleTypes.FLAME, at.x(), at.y(), at.z(), 0, 0.1, 0);
            }
            else if (left == 1 && level instanceof ServerLevel server)
            {
                final BlockPos fire = pos.relative(hit.getDirection());
                if (!level.mayInteract(player, pos) || !level.mayInteract(player, fire) || !player.mayUseItemAt(fire, hit.getDirection(), stack)) return;
                if (!level.getFluidState(fire).isEmpty()) return;
                final float chance = (float) FiremakingConfig.fireStarterChance() * (level.isRainingAt(pos.above()) ? .3f : 1f);
                final var original = server.getBlockState(pos);
                final var decision = FiremakingTargets.intercept(server, pos, original, hit.getDirection(), player, stack, true);
                if (decision != TFCEvents.Action.PASS)
                {
                    player.stopUsingItem();
                    return;
                }
                if (Torches.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (MetalLamp.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (Forge.ignite(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (BlastFurnace.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (Firebox.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (LogPiles.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original);
                    player.stopUsingItem(); return;
                }
                if (PowderKeg.light(server, pos, player)) { if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original); player.stopUsingItem(); return; }
                if (FiremakingTargets.special(server, pos, player)) { if (player instanceof net.minecraft.server.level.ServerPlayer p) StoneAdvancements.lit(p, original); player.stopUsingItem(); return; }
                final FirepitResult existing = firepit.test(server, pos, player, chance);
                if (existing != FirepitResult.PASS)
                {
                    final var after = server.getBlockState(pos);
                    if (existing == FirepitResult.SUCCESS && player instanceof net.minecraft.server.level.ServerPlayer p && original.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                        && !original.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                        && after.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
                        && after.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) StoneAdvancements.lit(p, original);
                    if (existing == FirepitResult.SUCCESS) player.stopUsingItem();
                    return;
                }
                if (level.getBlockState(pos).getBlock() instanceof PotteryKiln && PotteryKiln.light(server, pos))
                {
                    if (player instanceof net.minecraft.server.level.ServerPlayer p)
                        StoneAdvancements.lit(p, server.getBlockState(pos));
                    player.stopUsingItem();
                    return;
                }
                final FirepitResult created = firepit.test(server, fire, player, chance);
                if (created != FirepitResult.PASS)
                {
                    if (created == FirepitResult.SUCCESS) player.stopUsingItem();
                    return;
                }
                final var target = level.getBlockState(pos);
                BlockPos firePos = fire;
                if (!target.isCollisionShapeFullBlock(level, pos))
                {
                    firePos = pos;
                    final var fuel = FlammableBlockRegistry.getDefaultInstance().get(target.getBlock());
                    if (fuel != null && fuel.getBurnOdds() > 0 && (target.canBeReplaced() || target.getCollisionShape(level, pos).isEmpty()))
                        level.destroyBlock(pos, false);
                }
                if (BaseFireBlock.canBePlacedAt(level, firePos, hit.getDirection()))
                {
                    level.setBlock(firePos, BaseFireBlock.getState(level, firePos), Block.UPDATE_ALL);
                    level.playSound(null, firePos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1f, 1f);
                    player.stopUsingItem();
                }
            }
        }
    }
}
