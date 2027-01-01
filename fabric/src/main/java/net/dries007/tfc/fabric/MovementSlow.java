/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Slows living things inside leaves, plants, snow and thatch by the single worst factor of the blocks they touch,
 * without changing jumps.
 */
public final class MovementSlow
{
    private static final TagKey<EntityType<?>> IGNORES_SNOW = TagKey.create(Registries.ENTITY_TYPE, LFC.id("ignores_snow"));
    private static final TagKey<EntityType<?>> DESTROYED_BY_LEAVES = TagKey.create(Registries.ENTITY_TYPE, LFC.id("destroyed_by_leaves"));
    private static volatile Map<Block, Float> plants;

    private static Map<Block, Float> plants()
    {
        Map<Block, Float> map = plants;
        if (map == null)
        {
            map = new IdentityHashMap<>();
            for (var entry : Geology.template("plant_speeds").entrySet())
                for (String name : new String[] {"plant/" + entry.getKey(), "plant/" + entry.getKey() + "_plant"})
                {
                    final Block block = BuiltInRegistries.BLOCK.getOptional(LFC.id(name)).orElse(null);
                    if (block != null) map.put(block, entry.getValue().getAsFloat());
                }
            plants = map;
        }
        return map;
    }

    static boolean isPlant(BlockState state) { return plants().containsKey(state.getBlock()); }

    static float factor(BlockState state)
    {
        return factor(state, TFCConfig.SERVER);
    }

    private static float factor(BlockState state, net.dries007.tfc.fabric.config.ServerConfig config)
    {
        final Block block = state.getBlock();
        if (block instanceof SnowLayerBlock) return config.enableSnowSlowEntities.get() ? 0.6f : 1;
        if (block instanceof Thatch) return state.getFluidState().isEmpty() ? config.thatchMovementMultiplier.get().floatValue() : 1;
        final float leaves = config.leavesMovementModifier.get().floatValue();
        if (Wood.isLeaves(state)) return state.getFluidState().isEmpty() ? leaves : 1;
        if (GroundCover.isFallenLeaves(state))
        {
            final int layers = state.getValue(BlockStateProperties.LAYERS);
            return layers == 1 || !state.getFluidState().isEmpty() ? 1 : layers / 8f * leaves;
        }
        if (state.hasProperty(BerryPlants.LIFE) || block instanceof BerryDead || block instanceof BananaPlants.Dead)
            return state.hasProperty(BerryPlants.STAGE) ? Mth.lerp((1 + state.getValue(BerryPlants.STAGE)) / 3f, 1f, leaves) : leaves;
        return Mth.lerp(config.plantsMovementModifier.get().floatValue(), plants().getOrDefault(block, 1f), 1f);
    }

    public static void apply(LivingEntity entity)
    {
        final Level level = entity.level();
        final var box = entity.getBoundingBox();
        final BlockPos min = BlockPos.containing(box.minX + 1e-7, box.minY + 1e-7, box.minZ + 1e-7),
            max = BlockPos.containing(box.maxX - 1e-7, box.maxY - 1e-7, box.maxZ - 1e-7);
        if (!level.hasChunksAt(min, max)) return;
        float factor = 1;
        for (BlockPos pos : BlockPos.betweenClosed(min, max))
        {
            final BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.getBlock() instanceof SnowLayerBlock && entity.is(IGNORES_SNOW)) return;
            factor = Math.min(factor, factor(state, TFCConfig.server(level)));
        }
        if (factor >= 1) return;
        final Vec3 motion = entity.getDeltaMovement();
        // Acceleration is weaker in the air, so a jump is slowed less than a walk.
        final float horizontal = entity.onGround() ? factor : 0.25f * (factor + 3);
        entity.setDeltaMovement(motion.multiply(horizontal, motion.y < 0 ? 1 - 0.2f * (1 - factor) : 1, horizontal));
        if (entity.fallDistance > 5) entity.causeFallDamage(entity.fallDistance - 5, 1f, entity.damageSources().fall());
        entity.fallDistance = 0;
    }

    /** Leaves shed when something moves through them. */
    static void insideLeaves(Level level, Entity entity)
    {
        if (!(level instanceof ServerLevel server)) return;
        if (entity.is(DESTROYED_BY_LEAVES)) entity.kill(server);
        if (level.getRandom().nextInt(20) == 0 && (entity.xOld != entity.getX() || entity.zOld != entity.getZ() || entity.yOld != entity.getY()))
            Particles.leaves(server, entity.getX(), entity.getEyeY() - 0.25, entity.getZ(), 3);
    }

    private MovementSlow() {}
}
