/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.dries007.tfc.fabric.util.data.DataManagers;
import net.dries007.tfc.fabric.util.data.Drinkable;

/** Runtime parity checks. The 26.4 registry loader already rejects undecodable recipes atomically. */
public final class SelfTests
{
    public static final boolean ENABLED = Boolean.getBoolean("tfc.enableDebugSelfTests");

    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(SelfTests::validate);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) validate(server);
        });
    }

    private static void validate(MinecraftServer server)
    {
        if (ENABLED)
        {
            final var mod = FabricLoader.getInstance().getModContainer(LFC.MOD_ID).orElseThrow();
            final var missing = new LinkedHashSet<Identifier>();
            int tables = 0;
            for (var block : BuiltInRegistries.BLOCK)
            {
                var key = block.getLootTable().orElse(null);
                if (key == null || !key.identifier().getNamespace().equals(LFC.MOD_ID)) continue;
                var id = key.identifier();
                // Dynamic drops have no bundled table. Every supplied table must reach the live registry.
                if (mod.findPath("data/tfc/loot_table/" + id.getPath() + ".json").isEmpty()) continue;
                tables++;
                if (server.reloadableRegistries().getLootTable(key) == LootTable.EMPTY) missing.add(id);
            }
            if (tables == 0 || !missing.isEmpty()) throw new IllegalStateException("Missing TFC block loot tables: " + missing);
            LFC.LOGGER.info("Server self tests passed for {} block loot tables", tables);
        }
        if (!TFCConfig.COMMON.enableDatapackTests.get()) return;
        final var errors = new LinkedHashSet<String>();
        final Map<Object, Identifier> unique = new HashMap<>();
        for (var fluid : fluids(null, LFC.id("usable_in_jug")))
            if (Drinkable.get(fluid) == null)
                LFC.LOGGER.warn("No drinkable definition for jug fluid {}", BuiltInRegistries.FLUID.getKey(fluid));
        var recipes = server.getRecipeManager().getRecipes();
        for (var holder : recipes)
        {
            Identifier id = holder.id().identifier();
            switch (holder.value())
            {
                case PotMachineRecipe pot -> checkFluids(errors, id, "pot", pot.value().fluid(), null);
                case BarrelMachineRecipe barrel -> {
                    var data = barrel.value();
                    checkFluids(errors, id, "barrel", data.fluid(), data.fluidTag());
                    checkFluids(errors, id, "barrel", data.outputFluid(), null);
                }
                case ForgeBloomRecipe bloom -> {
                    var fluid = bloom.fluid().getAsJsonObject();
                    for (var option : fluids(field(fluid, "fluid"), field(fluid, "tag")))
                        unique(errors, id, unique, option);
                }
                case LoomMachineRecipe loom -> items(loom.ingredient()).forEach(item -> unique(errors, id, unique, item));
                case CastingRecipe casting -> {
                    String name = casting.fluid().fluid();
                    for (var mold : items(casting.mold()))
                        for (var fluid : name.startsWith("#") ? fluids(null, Identifier.parse(name.substring(1))) : fluids(Identifier.parse(name), null))
                        {
                            var key = BuiltInRegistries.FLUID.getKey(fluid);
                            if (Casting.capacity(server.overworld(), new ItemStack(mold), MetalAlloy.fluidKey(key)) < casting.fluid().amount())
                                errors.add(id + " cannot fit " + key + " in " + mold);
                        }
                }
                case FirepitHeatingRecipe heat -> {
                    for (String ingredient : heat.ingredients())
                        for (var item : items(ingredient.startsWith("@json:") ? JsonParser.parseString(ingredient.substring(6))
                            : new com.google.gson.JsonPrimitive(ingredient)))
                            if (DataManagers.heat(new ItemStack(item)) == null)
                                errors.add(id + " missing heat definition for " + item);
                }
                default -> {}
            }
        }
        if (errors.isEmpty()) LFC.LOGGER.info("Data pack self tests passed for {} recipes", recipes.size());
        else LFC.LOGGER.error("Data pack self tests found {} problems: {}", errors.size(), errors);
    }

    private static Identifier field(com.google.gson.JsonObject json, String name)
    { return json.has(name) ? Identifier.parse(json.get(name).getAsString()) : null; }

    private static void unique(Set<String> errors, Identifier id, Map<Object, Identifier> seen, Object key)
    {
        var other = seen.putIfAbsent(key, id);
        if (other != null && !other.equals(id)) errors.add(id + " and " + other + " share " + key);
    }

    private static Set<Fluid> fluids(Identifier fluid, Identifier tag)
    {
        final var values = new LinkedHashSet<Fluid>();
        if (fluid != null) BuiltInRegistries.FLUID.getOptional(fluid).ifPresent(values::add);
        if (tag != null) BuiltInRegistries.FLUID.get(TagKey.create(Registries.FLUID, tag))
            .ifPresent(set -> set.forEach(holder -> values.add(holder.value())));
        return values;
    }

    private static void checkFluids(Set<String> errors, Identifier recipe, String device, Identifier id, Identifier tag)
    {
        var allowed = TagKey.create(Registries.FLUID, LFC.id("usable_in_" + device));
        for (var fluid : fluids(id, tag))
            if (fluid != Fluids.EMPTY && !fluid.builtInRegistryHolder().is(allowed))
                errors.add(recipe + " uses " + fluid + " outside " + allowed.location());
    }

    // Expand the item selectors only. Trait and heat predicates do not introduce new item ids.
    private static Set<Item> items(JsonElement value)
    {
        var result = new LinkedHashSet<Item>();
        if (value.isJsonArray()) value.getAsJsonArray().forEach(child -> result.addAll(items(child)));
        else if (value.isJsonObject())
        {
            var obj = value.getAsJsonObject();
            if (obj.has("tag")) return items(new com.google.gson.JsonPrimitive("#" + obj.get("tag").getAsString()));
            for (String key : new String[]{"item", "ingredient", "children"})
                if (obj.has(key)) return items(obj.get(key));
        }
        else if (value.isJsonPrimitive())
        {
            String name = value.getAsString();
            if (name.startsWith("#")) BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, Identifier.parse(name.substring(1))))
                .ifPresent(set -> set.forEach(holder -> result.add(holder.value())));
            else BuiltInRegistries.ITEM.getOptional(Identifier.parse(name)).ifPresent(result::add);
        }
        return result;
    }

    private SelfTests() {}
}
