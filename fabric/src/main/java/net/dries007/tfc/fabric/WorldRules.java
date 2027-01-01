/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The original's changes to vanilla mobs, fire, fluids, items and chat. */
public final class WorldRules
{
    private static final TagKey<EntityType<?>> MONSTERS = TagKey.create(Registries.ENTITY_TYPE, LFC.id("monsters"));
    private static final TagKey<Block> MONSTER_SPAWNS_ON = TagKey.create(Registries.BLOCK, LFC.id("monster_spawns_on"));
    private static final TagKey<Item> DISABLED_HELD = item("disabled_monster_held_items"), SKELETON_WEAPONS = item("skeleton_weapons"),
        FEET = item("mob_feet_armor"), LEGS = item("mob_leg_armor"), CHEST = item("mob_chest_armor"), HEAD = item("mob_head_armor");
    private static final TagKey<net.minecraft.world.level.material.Fluid> SLUICE_WATER = TagKey.create(Registries.FLUID, LFC.id("usable_in_sluice"));
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz";

    private static TagKey<Item> item(String name) { return TagKey.create(Registries.ITEM, LFC.id(name)); }
    private static Optional<Item> randomItem(TagKey<Item> tag, RandomSource random)
    { return BuiltInRegistries.ITEM.getRandomElementOf(tag, random).map(holder -> holder.value()); }

    static void register()
    {
        final TagKey<Item> shovels = TagKey.create(Registries.ITEM, net.minecraft.resources.Identifier.parse("c:tools/shovel"));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(level instanceof ServerLevel server) || player.isSpectator()) return InteractionResult.PASS;
            final ItemStack tool = player.getItemInHand(hand);
            if (!tool.is(ItemTags.SHOVELS) && !tool.is(shovels)) return InteractionResult.PASS;
            final BlockPos pos = hit.getBlockPos();
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), tool)) return InteractionResult.PASS;
            final var decision = douse(server, pos, new AABB(pos), player);
            if (decision == TFCEvents.Action.PASS) return InteractionResult.PASS;
            if (decision == TFCEvents.Action.DENY) return InteractionResult.FAIL;
            if (!player.isCreative()) tool.hurtAndBreak(1, player, hand);
            return InteractionResult.SUCCESS;
        });
        ServerMessageDecoratorEvent.EVENT.register(ServerMessageDecoratorEvent.CONTENT_PHASE, (sender, message) -> {
            final float chance = sender == null ? 0 : slurChance(sender);
            return chance <= 0 ? message : Component.literal(slur(message.getString(), chance, sender.getRandom()));
        });
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            final ItemStack stack = player.getMainHandItem();
            if (player.isCreative() && level instanceof ServerLevel && OreTools.isScythe(stack)) stack.getItem().mineBlock(stack, level, state, pos, player);
        });
    }

    // Chat

    static float slurChance(ServerPlayer player)
    {
        final long expiry = Survival.intoxicationExpiry(player);
        if (expiry == Long.MIN_VALUE) return 0;
        return Mth.clampedMap(Math.max(0, expiry - CalendarSystem.playerTicks(player.level())) / (float) Survival.maxIntoxicationTicks(player), 0.2f, 1f, 0f, 0.7f);
    }

    static String slur(String message, float chance, RandomSource random)
    {
        final String[] words = message.split(" ");
        for (int i = 0; i < words.length; i++)
        {
            String word = words[i];
            if (word.isEmpty()) continue;
            if (random.nextFloat() < chance && word.length() >= 2)
            {
                final int at = random.nextInt(word.length() - 1);
                word = word.substring(0, at) + word.charAt(at + 1) + word.charAt(at) + word.substring(at + 2);
            }
            if (random.nextFloat() < chance)
            {
                final int at = random.nextInt(word.length());
                word = word.substring(0, at) + String.valueOf(word.charAt(at)).repeat(1 + random.nextInt(3)) + word.substring(at + 1);
            }
            if (random.nextFloat() < chance)
            {
                final int at = random.nextInt(word.length());
                char letter = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
                if (Character.isUpperCase(word.charAt(random.nextInt(word.length())))) letter = Character.toUpperCase(letter);
                word = word.substring(0, at) + letter + word.substring(at + 1);
            }
            words[i] = word;
        }
        return String.join(" ", words);
    }

    // Mobs

    /** Monsters appear only in complete darkness underground, on natural ground. */
    public static boolean blocksSpawn(EntityType<?> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos)
    {
        if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION && reason != EntitySpawnReason.REINFORCEMENT) return false;
        if (!type.builtInRegistryHolder().is(MONSTERS) || !(level.getLevel().getChunkSource().getGenerator() instanceof TFCChunkGenerator)) return false;
        if (!TFCConfig.SERVER.enableVanillaMonsters.get()) return true;
        if (TFCConfig.SERVER.enableVanillaMonstersOnSurface.get()) return false;
        return type != SLIME && level.getRawBrightness(pos, 0) != 0
            || level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) <= pos.getY()
            || !level.getBlockState(pos.below()).is(MONSTER_SPAWNS_ON);
    }
    private static final EntityType<?> SLIME = BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("slime"));

    public static Item equipment(EquipmentSlot slot)
    {
        final TagKey<Item> tag = switch (slot) { case FEET -> FEET; case LEGS -> LEGS; case CHEST -> CHEST; case HEAD -> HEAD; default -> null; };
        return tag == null ? null : randomItem(tag, RandomSource.create()).orElse(null);
    }

    /** Runs for entities that are new to the world. Returns true when the entity must not appear. */
    public static boolean joining(ServerLevel level, Entity entity)
    {
        if (entity instanceof LightningBolt lightning)
        {
            if (!TFCConfig.SERVER.enableLightning.get()) return true;
            if (TFCConfig.SERVER.enableLightningStrippingLogs.get()) stripLogs(level, lightning.blockPosition());
        }
        if (entity instanceof Monster monster && !TFCConfig.SERVER.enableVanillaMobsSpawningWithVanillaEquipment.get())
            for (InteractionHand hand : InteractionHand.values())
                if (monster.getItemInHand(hand).is(DISABLED_HELD)) monster.setItemInHand(hand, ItemStack.EMPTY);
        if (!TFCConfig.SERVER.enableChickenJockies.get() && (entity instanceof Chicken chicken && chicken.isChickenJockey()
            || entity.getVehicle() instanceof Chicken mount && mount.isChickenJockey())) return true;
        if (entity instanceof Skeleton skeleton)
            skeleton.setItemSlot(EquipmentSlot.MAINHAND, randomItem(SKELETON_WEAPONS, level.getRandom()).orElse(Items.BOW).getDefaultInstance());
        return !TFCConfig.SERVER.enableVanillaGolems.get() && (entity instanceof IronGolem || entity instanceof SnowGolem)
            || !TFCConfig.SERVER.enableVanillaSkeletonHorseSpawning.get() && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).equals(net.minecraft.resources.Identifier.withDefaultNamespace("skeleton_horse"));
    }

    private static void stripLogs(ServerLevel level, BlockPos center)
    {
        final RandomSource random = level.getRandom();
        if (random.nextFloat() >= 0.2f) return;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -5, -5), center.offset(5, 5, 5)))
            if (random.nextInt(3) == 0 && pos.distSqr(center) <= 25)
            {
                final BlockState state = level.getBlockState(pos);
                final Block stripped = Wood.STRIPPED.get(state.getBlock());
                if (stripped != null) level.setBlockAndUpdate(pos, stripped.withPropertiesOf(state));
            }
    }

    /** Mobs burn by the sun where they stand, unless it rains or snows there. */
    public static boolean burnsInDaylight(ServerLevel level, BlockPos pos)
    { return Solar.skyDarken(level, pos) < 4 && SurvivalWeather.precipitation(level, pos) == Biome.Precipitation.NONE; }

    // Fluids

    static BlockState hardened(String rock) { return LFC.block("rock/hardened/" + rock).defaultBlockState(); }
    public static BlockState cooledLava(BlockState state)
    {
        return state.is(Blocks.STONE) ? hardened("gabbro") : state.is(Blocks.COBBLESTONE) ? hardened("rhyolite") : state.is(Blocks.BASALT) ? hardened("basalt") : state;
    }

    /** Aqueducts and sluice outlets carry water without becoming new sources. */
    public static boolean isNotSource(BlockGetter level, BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof StoneAqueduct) return true;
        if (!state.getFluidState().is(SLUICE_WATER)) return false;
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BlockState sluice = level.getBlockState(pos.relative(direction).above());
            if (sluice.getBlock() instanceof WoodSluice && !sluice.getValue(WoodSluice.UPPER) && sluice.getValue(WoodSluice.FACING) == direction.getOpposite()) return true;
        }
        return false;
    }

    // Items

    /** Hot items on the ground cool in water, snow and ice. */
    public static void coolDropped(ItemEntity entity)
    {
        if (!(entity.level() instanceof ServerLevel level) || entity.tickCount == 0 || !TFCConfig.SERVER.coolHotItemEntities.get()
            || entity.tickCount % TFCConfig.SERVER.ticksBeforeItemCool.get() != 0) return;
        final ItemStack stack = entity.getItem();
        final HeatComponent heat = stack.get(HeatComponent.TYPE);
        final float temperature = heat == null ? 0 : heat.temperature(stack, CalendarSystem.playerTicks(level));
        if (temperature <= 0) return;
        final RandomSource random = level.getRandom();
        final BlockPos pos = entity.blockPosition(), below = pos.below();
        final BlockState state = level.getBlockState(pos), under = level.getBlockState(below);
        float amount = 0;
        if (state.getFluidState().is(FluidTags.WATER))
        {
            amount = 50;
            if (random.nextFloat() < 0.001f && state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        else if (state.is(Blocks.SNOW))
        {
            amount = 70;
            if (random.nextFloat() < 0.1f)
            {
                final int layers = state.getValue(SnowLayerBlock.LAYERS);
                if (layers > 1) level.destroyBlock(pos, false);
                level.setBlockAndUpdate(pos, layers > 1 ? state.setValue(SnowLayerBlock.LAYERS, layers - 1) : Blocks.AIR.defaultBlockState());
            }
        }
        else if (under.is(Blocks.SNOW_BLOCK))
        {
            amount = 75;
            if (random.nextFloat() < 0.1f) level.destroyBlock(below, false);
        }
        else if (under.is(Blocks.ICE) || under.is(Blocks.FROSTED_ICE) || under.is(LFC.block("sea_ice")))
        {
            amount = 100;
            if (random.nextFloat() < 0.01f)
                level.setBlockAndUpdate(below, under.is(LFC.block("sea_ice")) ? LFC.block("fluid/salt_water").defaultBlockState() : Blocks.WATER.defaultBlockState());
        }
        else if (under.is(Blocks.PACKED_ICE) || under.is(Blocks.BLUE_ICE))
        {
            amount = 125;
            if (random.nextFloat() < 0.005f) level.setBlockAndUpdate(below, Blocks.WATER.defaultBlockState());
        }
        if (amount <= 0) return;
        final ItemStack cooled = stack.copy();
        HeatComponent.setTemperature(cooled, level, Math.max(0, temperature - amount));
        entity.setItem(cooled);
        BuiltInRegistries.SOUND_EVENT.getOptional(LFC.id("item.cool")).ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS, 1, 0.9f + random.nextFloat() * 0.2f));
        level.sendParticles(ParticleTypes.SMOKE, entity.getX(), entity.getY(), entity.getZ(), 1, 0, 0, 0, 1);
    }

    // Fire

    public static void projectileHit(net.minecraft.world.entity.projectile.Projectile projectile, HitResult hit)
    {
        if (!(projectile.level() instanceof ServerLevel level)) return;
        if (projectile instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion potion)
        {
            final var contents = potion.getItem().get(DataComponents.POTION_CONTENTS);
            if (contents != null && contents.is(net.minecraft.world.item.alchemy.Potions.WATER) && !contents.hasEffects())
            {
                final double wide = potion.getItem().is(Items.LINGERING_POTION) ? 4 : 2;
                douse(level, potion.getBoundingBox().inflate(wide, 2, wide), projectile.getOwner() instanceof Player player ? player : null);
            }
        }
        if (TFCConfig.SERVER.enableFireArrowSpreading.get() && hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK && projectile.isOnFire())
            FiremakingTargets.start(level, block.getBlockPos(), block.getDirection(), null, true, 1);
    }

    static void douse(ServerLevel level, AABB bounds, Player player)
    {
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, bounds, LivingEntity::isOnFire)) entity.clearFire();
        for (var axolotl : level.getEntitiesOfClass(net.minecraft.world.entity.animal.axolotl.Axolotl.class, bounds)) axolotl.rehydrate();
        BlockPos.betweenClosedStream(bounds).forEach(pos -> douse(level, pos.immutable(), bounds, player));
    }

    /** Puts out whatever burns at this position. */
    static boolean douse(ServerLevel level, BlockPos pos, Player player)
    {
        return douse(level, pos, new AABB(pos), player) == TFCEvents.Action.HANDLED;
    }

    private static TFCEvents.Action douse(ServerLevel level, BlockPos pos, AABB bounds, Player player)
    {
        final BlockState state = level.getBlockState(pos);
        final var decision = TFCEvents.DOUSE_FIRE.invoker().douse(level, pos, state, bounds, player);
        if (decision != TFCEvents.Action.PASS) return decision;
        return extinguish(level, pos, state, player) ? TFCEvents.Action.HANDLED : TFCEvents.Action.PASS;
    }

    private static boolean extinguish(ServerLevel level, BlockPos pos, BlockState state, Player player)
    {
        if (state.isAir()) return false;
        if (state.is(BlockTags.FIRE)) { level.removeBlock(pos, false); hiss(level, pos); return true; }
        if (AbstractCandleBlock.isLit(state)) { AbstractCandleBlock.extinguish(null, state, level, pos); return true; }
        if (CampfireBlock.isLitCampfire(state))
        {
            level.levelEvent(player, 1009, pos, 0);
            CampfireBlock.douse(player, level, pos, state);
            level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, false));
            return true;
        }
        if (Torches.extinguish(level, pos, state) || FireJackLantern.extinguish(level, pos, state)) return true;
        final var entity = level.getBlockEntity(pos);
        if (state.getBlock() instanceof MetalLamp && state.getValueOrElse(BlockStateProperties.LIT, false))
        {
            hiss(level, pos);
            level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, false));
            return true;
        }
        if (entity instanceof FirepitData pit) return pit.extinguish(level);
        if (entity instanceof ForgeData forge) return forge.extinguish(level);
        if (entity instanceof BlastFurnaceData furnace) return furnace.extinguish(level);
        if (entity instanceof FireboxData firebox) return firebox.extinguish(level);
        if (entity instanceof PowderKegData keg && state.getValueOrElse(BlockStateProperties.LIT, false)) { keg.setLit(level, false, player); return true; }
        if (entity instanceof CrucibleData crucible) crucible.coolInstantly();
        return false;
    }

    static void hiss(ServerLevel level, BlockPos pos) { level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 0.9f + level.getRandom().nextFloat() * 0.2f); }

    /** Vines hold on to leaves, though leaves can be walked through. */
    public static boolean holdsVines(BlockState state) { return Wood.isLeaves(state) || state.getBlock() instanceof BerryBranch.Leaves; }

    /** Pistons push the water out of blocks that hold it. */
    public static BlockState withoutFluid(BlockState state)
    {
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
        return state.hasProperty(WoodWater.FLUID) ? state.setValue(WoodWater.FLUID, WoodWater.Content.EMPTY) : state;
    }

    /** Tadpoles grow into this mod's frogs. */
    public static boolean growTadpole(net.minecraft.world.entity.animal.frog.Tadpole tadpole)
    {
        if (!(tadpole.level() instanceof ServerLevel level)) return false;
        if (!(BuiltInRegistries.ENTITY_TYPE.getValue(LFC.id("frog")).create(level, EntitySpawnReason.CONVERSION) instanceof net.minecraft.world.entity.Mob frog)) return false;
        frog.snapTo(tadpole.getX(), tadpole.getY(), tadpole.getZ(), tadpole.getYRot(), tadpole.getXRot());
        frog.finalizeSpawn(level, level.getCurrentDifficultyAt(frog.blockPosition()), EntitySpawnReason.CONVERSION, null);
        frog.setNoAi(tadpole.isNoAi());
        if (tadpole.hasCustomName()) { frog.setCustomName(tadpole.getCustomName()); frog.setCustomNameVisible(tadpole.isCustomNameVisible()); }
        frog.setPersistenceRequired();
        tadpole.playSound(SoundEvents.TADPOLE_GROW_UP, 0.15f, 1);
        level.addFreshEntityWithPassengers(frog);
        tadpole.discard();
        return true;
    }

    private WorldRules() {}
}
