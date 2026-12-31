/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.dries007.tfc.fabric.common.recipes.ingredients.BlockIngredient;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** The original tfc:chiseled criterion, matching the resulting block state. */
final class StoneChiseledTrigger extends SimpleCriterionTrigger<StoneChiseledTrigger.Instance>
{
    private static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
        LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Instance::player),
        BlockIngredient.CODEC.fieldOf("ingredient").forGetter(Instance::ingredient)
    ).apply(i, Instance::new));
    private static final StoneChiseledTrigger INSTANCE = new StoneChiseledTrigger();
    private static final StoneChiseledTrigger LIT = new StoneChiseledTrigger();
    private static final StoneChiseledTrigger FIREPIT = new StoneChiseledTrigger();
    private static final StoneChiseledTrigger ROCK_ANVIL = new StoneChiseledTrigger();

    static void register()
    {
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, LFC.id("chiseled"), INSTANCE);
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, LFC.id("lit"), LIT);
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, LFC.id("firepit_created"), FIREPIT);
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, LFC.id("rock_anvil"), ROCK_ANVIL);
    }
    static void firepitCreated(ServerPlayer player, BlockState state) { FIREPIT.trigger(player, instance -> instance.ingredient.test(state)); }
    static void rockAnvil(ServerPlayer player, BlockState state) { ROCK_ANVIL.trigger(player, instance -> instance.ingredient.test(state)); }
    static void lit(ServerPlayer player, BlockState state) { LIT.trigger(player, instance -> instance.ingredient.test(state)); }
    static void chiseled(ServerPlayer player, BlockState result) { INSTANCE.trigger(player, instance -> instance.ingredient.test(result)); }
    @Override public Codec<Instance> codec() { return CODEC; }
    record Instance(Optional<Holder<LootItemCondition>> player, BlockIngredient ingredient) implements SimpleInstance {}
}
