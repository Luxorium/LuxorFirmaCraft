/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** The synced TFC food-trait registry, extensible by addons. */
public final class FoodTraits
{
    public static final ResourceKey<Registry<FoodTrait>> KEY = ResourceKey.createRegistryKey(LFC.id("food_trait"));
    public static final Registry<FoodTrait> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    public static final FoodTrait SALTED = builtin("salted", 1), BRINED = builtin("brined", 2), PICKLED = builtin("pickled", 3),
        PRESERVED = builtin("preserved", 4), PRESERVED_IN_VINEGAR = builtin("vinegar", 5), CHARCOAL_GRILLED = builtin("charcoal_grilled", 6),
        WOOD_GRILLED = builtin("wood_grilled", 7), BURNT_TO_A_CRISP = builtin("burnt_to_a_crisp", 8), WILD = builtin("wild", 9), CANNED = builtin("canned", 10);
    private static volatile int cachedSize = -1;
    private static volatile List<Identifier> cachedExtras = List.of();
    private static FoodTrait builtin(String name, int index) { return register(LFC.id(name), new FoodTrait(index, "tfc.tooltip.food_trait." + name)); }
    public static FoodTrait register(Identifier id, FoodTrait trait) { return Registry.register(REGISTRY, id, trait); }
    public static void bootstrap() {}
    static List<Identifier> extraIds()
    {
        int size = REGISTRY.size();
        if (size != cachedSize) {
            cachedExtras = REGISTRY.entrySet().stream().filter(e -> e.getValue().builtinIndex() < 0)
                .map(e -> e.getKey().identifier()).sorted(Comparator.comparing(Identifier::toString)).toList();
            cachedSize = size;
        }
        return cachedExtras;
    }
    static Map<Identifier, Float> extraValues()
    {
        var ids = extraIds();
        if (ids.isEmpty()) return Map.of();
        var values = new LinkedHashMap<Identifier, Float>();
        for (var id : ids) values.put(id, REGISTRY.getValue(id).supplied());
        return Map.copyOf(values);
    }
    static List<Float> snapshot(List<Float> base, Map<Identifier, Float> extras)
    {
        var ids = extraIds();
        if (ids.isEmpty()) return base;
        var values = new ArrayList<>(base);
        for (var id : ids) values.add(extras.getOrDefault(id, Float.NaN));
        return List.copyOf(values);
    }
    static float modifier(Identifier id, List<Float> settings)
    {
        FoodTrait trait = REGISTRY.getValue(id);
        return trait == null ? Float.NaN : modifier(trait, settings);
    }
    static float modifier(FoodTrait trait, List<Float> settings)
    {
        int index = trait.builtinIndex();
        if (index < 0) {
            Identifier id = REGISTRY.getKey(trait);
            if (id == null) return Float.NaN;
            int extra = extraIds().indexOf(id);
            if (extra < 0) return Float.NaN;
            index = 11 + extra;
        }
        return index < settings.size() ? settings.get(index) : Float.NaN;
    }
    private FoodTraits() {}
}
