/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;

import net.dries007.tfc.fabric.config.TFCConfig;

/** Pick a baked model from the current deposit definition, including after a server data reload. */
record PanModel(Map<Identifier, ItemModel> models) implements ItemModel
{
    private static final Identifier EMPTY = LFC.id("item/pan/empty");

    static void register()
    {
        Registry.register(BuiltInClientRegistries.ITEM_MODEL_TYPE, LFC.id("pan"), Unbaked.CODEC);
    }

    record Unbaked(List<Identifier> stages) implements ItemModel.Unbaked
    {
        static final MapCodec<Unbaked> CODEC = Identifier.CODEC.listOf().fieldOf("stages").xmap(Unbaked::new, Unbaked::stages);
        @Override public MapCodec<Unbaked> type() { return CODEC; }

        private Map<Identifier, Identifier> locations()
        {
            final Map<Identifier, Identifier> locations = new HashMap<>();
            locations.put(EMPTY, EMPTY);
            // The converted resource pack keeps the original stage ids in its data.
            for (Identifier stage : stages)
                locations.put(stage, stage.withPath(path -> path.replaceFirst("^item/pan/", "item/ore_pan/")));
            for (String name : TFCConfig.CLIENT.additionalSpecialModels.get())
            {
                final Identifier id = Identifier.tryParse(name);
                if (id != null) locations.putIfAbsent(id, id);
            }
            return locations;
        }

        @Override public void resolveDependencies(ResolvableModel.Resolver resolver)
        {
            locations().values().forEach(resolver::markDependency);
        }

        @Override public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transform)
        {
            final Map<Identifier, ItemModel> models = new HashMap<>();
            locations().forEach((id, model) -> models.put(id, new CuboidItemModelWrapper.Unbaked(model, Optional.empty(), List.of()).bake(context, transform)));
            return new PanModel(Map.copyOf(models));
        }
    }

    static Identifier stage(ItemStack stack, int useTicks)
    {
        final var deposit = OrePan.definition(stack);
        if (deposit == null || deposit.modelStages().isEmpty()) return EMPTY;
        final var stages = deposit.modelStages();
        return stages.get(Math.clamp(Math.round((float) useTicks / OrePan.USE_TIME * stages.size()), 0, stages.size() - 1));
    }

    @Override public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext context,
        ClientLevel level, ItemOwner owner, int seed)
    {
        final var player = Minecraft.getInstance().player;
        final int ticks = context.firstPerson() && player != null && player.getUseItem().is(stack.getItem()) ? player.getTicksUsingItem() : 0;
        models.getOrDefault(stage(stack, ticks), models.get(EMPTY)).update(state, stack, resolver, context, level, owner, seed);
    }
}
