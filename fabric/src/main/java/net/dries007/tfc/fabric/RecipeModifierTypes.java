/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Set;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** The codec and execution behavior for a recipe output modifier. */
public final class RecipeModifierTypes
{
    public static final ResourceKey<Registry<Type>> KEY = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("tfc", "item_stack_modifiers"));
    public static final Registry<Type> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();

    @FunctionalInterface
    public interface Applier
    {
        ItemStack apply(RecipeOutput.Modifier modifier, ItemStack output, ItemStack input, ServerLevel level, List<ItemStack> all);
    }

    public record Type(MapCodec<RecipeOutput.Modifier> codec, StreamCodec<RegistryFriendlyByteBuf, RecipeOutput.Modifier> stream,
                       Applier applier, boolean dependsOnInput, boolean producesStack) {}

    public static Type register(Identifier id, Type type) { return Registry.register(REGISTRY, id, type); }
    static Type type(String name)
    {
        final Type type = REGISTRY.getValue(Identifier.parse(name));
        if (type == null) throw new IllegalArgumentException("Unknown output modifier " + name);
        return type;
    }

    static void bootstrap()
    {
        final Set<String> depends = Set.of("copy_input", "copy_heat", "empty_bowl", "remove_dye", "flower_cutting", "add_glass", "add_powder");
        final Set<String> produces = Set.of("copy_input", "empty_bowl", "crafting_remainder", "remove_dye", "flower_cutting");
        for (String name : List.of("copy_input", "copy_food", "copy_oldest_food", "copy_heat", "copy_forging_bonus",
            "reset_food", "empty_bowl", "flower_cutting", "add_bait_to_rod", "add_glass", "add_powder", "crafting_remainder",
            "damage_crafting_remainder", "add_trait", "remove_trait", "round_creation_date", "add_heat", "dye_leather",
            "remove_dye", "meal", "extra_products", "chance"))
        {
            final String id = "tfc:" + name;
            register(Identifier.parse(id), new Type(RecipeOutput.Modifier.codecFor(id), RecipeOutput.Modifier.streamFor(id),
                RecipeOutput::applyBuiltin, depends.contains(name), produces.contains(name)));
        }
    }

    private RecipeModifierTypes() {}
}
