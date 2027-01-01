/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;

final class LootFlags
{
    static final ContextKey<Boolean> ISOLATED = new ContextKey<>(LFC.id("isolated"));
    static final ContextKey<Boolean> BURNT_OUT = new ContextKey<>(LFC.id("burnt_out"));
    static final ContextKey<Boolean> SLUICE = new ContextKey<>(LFC.id("sluice"));
    static final ContextKeySet BLOCK_FLAGS = withFlags(LootContextParamSets.BLOCK, ISOLATED, BURNT_OUT);
    static final ContextKeySet SLUICE_CONTEXT = withFlags(LootContextParamSets.EMPTY, SLUICE, LootContextParams.ORIGIN);

    private static ContextKeySet withFlags(ContextKeySet base, ContextKey<?>... flags)
    {
        final ContextKeySet.Builder builder = new ContextKeySet.Builder();
        base.required().forEach(builder::required);
        base.allowed().stream().filter(key -> !base.required().contains(key)).forEach(builder::optional);
        for (ContextKey<?> flag : flags) builder.optional(flag);
        return builder.build();
    }

    private enum Flag implements LootItemCondition
    {
        IS_ISOLATED(ISOLATED), IS_BURNT_OUT(BURNT_OUT), IS_SLUICE(SLUICE);
        private final ContextKey<Boolean> key;
        private final MapCodec<Flag> codec;
        Flag(ContextKey<Boolean> key) { this.key = key; this.codec = MapCodec.unit(this); }
        @Override public MapCodec<Flag> codec() { return codec; }
        @Override public void validate(ValidationContext context) {}
        @Override public Boolean constantValue(ConstantConditionEvaluationContext context) { return null; }
        @Override public boolean test(LootContext context) { return context.hasParameter(key); }
    }

    private enum NotPredated implements LootItemCondition
    {
        INSTANCE;
        static final MapCodec<NotPredated> CODEC = MapCodec.unit(INSTANCE);
        private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> LAND = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, LFC.id("land_predators"));
        private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> OCEAN = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, LFC.id("ocean_predators"));
        @Override public MapCodec<NotPredated> codec() { return CODEC; }
        @Override public void validate(ValidationContext context) {}
        @Override public Boolean constantValue(ConstantConditionEvaluationContext context) { return null; }
        @Override public boolean test(LootContext context)
        {
            final var attacker = context.getOptional(LootContextParams.ATTACKING_ENTITY);
            return attacker == null || attacker instanceof net.minecraft.world.entity.player.Player ||
                !attacker.getType().builtInRegistryHolder().is(LAND) && !attacker.getType().builtInRegistryHolder().is(OCEAN);
        }
    }

    static void register()
    {
        LootFunctions.register();
        Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, LFC.id("not_predated"), NotPredated.CODEC);
        Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, LFC.id("is_isolated"), Flag.IS_ISOLATED.codec());
        Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, LFC.id("is_burnt_out"), Flag.IS_BURNT_OUT.codec());
        Registry.register(BuiltInRegistries.LOOT_CONDITION_TYPE, LFC.id("is_sluice"), Flag.IS_SLUICE.codec());
    }

    static void dropBlock(ServerLevel level, BlockPos pos, BlockState state, ContextKey<Boolean> flag)
    {
        state.getBlock().getLootTable().ifPresent(key -> {
            final LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.BLOCK_STATE, state)
                .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                .withParameter(flag, true).create(BLOCK_FLAGS);
            level.getServer().reloadableRegistries().getLootTable(key).getRandomItems(params)
                .forEach(stack -> Block.popResource(level, pos, stack));
        });
    }

    private LootFlags() {}
}
