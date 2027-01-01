/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

final class LootFunctions
{
    static void register()
    {
        Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE, LFC.id("rotten"), Rotten.CODEC);
        Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE, LFC.id("apply_stack_size"), ApplyWeight.CODEC);
        Registry.register(BuiltInRegistries.LOOT_FUNCTION_TYPE, LFC.id("copy_fluid"), CopyFluid.CODEC);
    }

    private static final class Rotten extends LootItemConditionalFunction
    {
        static final MapCodec<Rotten> CODEC = RecordCodecBuilder.mapCodec(i -> commonFields(i).apply(i, Rotten::new));
        Rotten(Optional<Holder<LootItemCondition>> condition) { super(condition); }
        @Override public MapCodec<Rotten> codec() { return CODEC; }
        @Override protected void validateCustom(ValidationContext context) {}
        @Override protected ItemStack run(ItemStack stack, LootContext context)
        {
            final SurvivalFood food = stack.get(SurvivalFood.TYPE);
            if (food != null) stack.set(SurvivalFood.TYPE, food.withDate(SurvivalFood.ROTTEN, -1));
            else if (SurvivalFood.profile(stack) != null) stack.set(SurvivalFood.TYPE, new SurvivalFood(SurvivalFood.ROTTEN));
            return stack;
        }
    }

    private static final class ApplyWeight extends LootItemConditionalFunction
    {
        static final MapCodec<ApplyWeight> CODEC = RecordCodecBuilder.mapCodec(i -> commonFields(i).apply(i, ApplyWeight::new));
        ApplyWeight(Optional<Holder<LootItemCondition>> condition) { super(condition); }
        @Override public MapCodec<ApplyWeight> codec() { return CODEC; }
        @Override protected void validateCustom(ValidationContext context) {}
        @Override protected ItemStack run(ItemStack stack, LootContext context)
        {
            if (!stack.isEmpty()) ItemSizeManager.get(stack).modifyWeight(stack);
            return stack;
        }
    }

    private static final class CopyFluid extends LootItemConditionalFunction
    {
        static final MapCodec<CopyFluid> CODEC = RecordCodecBuilder.mapCodec(i -> commonFields(i).apply(i, CopyFluid::new));
        CopyFluid(Optional<Holder<LootItemCondition>> condition) { super(condition); }
        @Override public MapCodec<CopyFluid> codec() { return CODEC; }
        @Override protected void validateCustom(ValidationContext context) {}
        @Override protected ItemStack run(ItemStack stack, LootContext context)
        {
            final var entity = context.getOptional(LootContextParams.BLOCK_ENTITY);
            if (entity == null || entity.getLevel() == null || stack.isEmpty()) return stack;
            final var source = FluidStorage.SIDED.find(entity.getLevel(), entity.getBlockPos(), entity.getBlockState(), entity, null);
            if (source == null) return stack;
            final SimpleContainer container = new SimpleContainer(stack.copy());
            final var itemContext = ContainerItemContext.ofSingleSlot(ContainerStorage.of(container, null).getSlot(0));
            final var target = itemContext.find(FluidStorage.ITEM);
            if (target == null) return stack;
            for (var view : source.nonEmptyViews())
            {
                final var fluid = view.getResource();
                final long available;
                try (var transaction = Transaction.openOuter()) { available = view.extract(fluid, Long.MAX_VALUE, transaction); }
                if (available <= 0) continue;
                try (var transaction = Transaction.openOuter())
                {
                    target.insert(fluid, available, transaction);
                    transaction.commit();
                }
                return container.getItem(0);
            }
            return stack;
        }
    }

    private LootFunctions() {}
}
