/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** Original `tfc:is_male` entity loot predicate. */
record HerdMaleCondition() implements LootItemCondition
{
    static final HerdMaleCondition INSTANCE = new HerdMaleCondition();
    static final MapCodec<HerdMaleCondition> CODEC = MapCodec.unit(INSTANCE);
    @Override public MapCodec<HerdMaleCondition> codec() { return CODEC; }
    @Override public void validate(net.minecraft.world.level.storage.loot.ValidationContext context) {}
    @Override public Boolean constantValue(ConstantConditionEvaluationContext context) { return null; }
    @Override public boolean test(LootContext context)
    {
        var entity = context.getOptional(LootContextParams.THIS_ENTITY);
        return entity instanceof LivestockAnimal animal && animal.male() || entity instanceof EquineMount mount && mount.tfcAnimal().male
            || entity instanceof RabbitAnimal rabbit && rabbit.male();
    }
}
