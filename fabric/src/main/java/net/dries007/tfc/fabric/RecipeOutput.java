/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.DyedItemColor;

/** Supported upstream ItemStackProvider forms, retaining modifier order and input count semantics. */
public record RecipeOutput(Optional<ItemStackTemplate> stack, List<RecipeOutput.Modifier> modifiers)
{
    private static final Set<String> SIMPLE = Set.of("tfc:copy_input", "tfc:copy_food", "tfc:copy_oldest_food",
        "tfc:copy_heat", "tfc:copy_forging_bonus", "tfc:reset_food", "tfc:empty_bowl", "tfc:crafting_remainder",
        "tfc:damage_crafting_remainder", "tfc:remove_dye", "tfc:round_creation_date", "tfc:add_glass", "tfc:add_powder", "tfc:flower_cutting", "tfc:add_bait_to_rod");
    private static final Set<String> TRAITS = Set.of("tfc:add_trait", "tfc:remove_trait");

    private static final Codec<JsonElement> JSON = Codec.PASSTHROUGH.xmap(value -> value.convert(JsonOps.INSTANCE).getValue(), value -> new Dynamic<>(JsonOps.INSTANCE, value));
    private static final StreamCodec<io.netty.buffer.ByteBuf, JsonElement> JSON_STREAM = ByteBufCodecs.STRING_UTF8.map(JsonParser::parseString, JsonElement::toString);

    public record Modifier(String type, Optional<Identifier> trait, Optional<DyeColor> color, Optional<Float> temperature, Optional<ItemStackTemplate> extra, Optional<Float> chance, Optional<JsonElement> food, Optional<JsonElement> portions, Optional<JsonElement> data)
    {
        private static final MapCodec<Modifier> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Identifier.CODEC.optionalFieldOf("trait").forGetter(Modifier::trait),
            DyeColor.CODEC.optionalFieldOf("color").forGetter(Modifier::color),
            Codec.FLOAT.optionalFieldOf("temperature").forGetter(Modifier::temperature),
            ItemStackTemplate.CODEC.optionalFieldOf("stack").forGetter(Modifier::extra),
            Codec.FLOAT.optionalFieldOf("chance").forGetter(Modifier::chance),
            JSON.optionalFieldOf("food").forGetter(Modifier::food),
            JSON.optionalFieldOf("portions").forGetter(Modifier::portions),
            JSON.optionalFieldOf("data").forGetter(Modifier::data)
        ).apply(i, (trait, color, temperature, extra, chance, food, portions, data) ->
            new Modifier("", trait, color, temperature, extra, chance, food, portions, data)));
        private static final StreamCodec<RegistryFriendlyByteBuf, Modifier> DATA_STREAM = StreamCodec.composite(
            ByteBufCodecs.optional(Identifier.STREAM_CODEC), Modifier::trait,
            ByteBufCodecs.optional(DyeColor.STREAM_CODEC), Modifier::color, ByteBufCodecs.optional(ByteBufCodecs.FLOAT), Modifier::temperature,
            ByteBufCodecs.optional(ItemStackTemplate.STREAM_CODEC), Modifier::extra, ByteBufCodecs.optional(ByteBufCodecs.FLOAT), Modifier::chance,
            ByteBufCodecs.optional(JSON_STREAM), Modifier::food, ByteBufCodecs.optional(JSON_STREAM), Modifier::portions,
            ByteBufCodecs.optional(JSON_STREAM), Modifier::data,
            (trait, color, temperature, extra, chance, food, portions, data) -> new Modifier("", trait, color, temperature, extra, chance, food, portions, data));
        static MapCodec<Modifier> codecFor(String type)
        {
            return DATA_CODEC.xmap(value -> value.withType(type), value -> value).validate(Modifier::validate);
        }
        static StreamCodec<RegistryFriendlyByteBuf, Modifier> streamFor(String type)
        {
            return DATA_STREAM.map(value -> value.withType(type), value -> value);
        }
        private Modifier withType(String type) { return new Modifier(type, trait, color, temperature, extra, chance, food, portions, data); }
        public static final Codec<Modifier> CODEC = RecipeModifierTypes.REGISTRY.byNameCodec().dispatch(
            modifier -> RecipeModifierTypes.type(modifier.type), RecipeModifierTypes.Type::codec);
        public static final StreamCodec<RegistryFriendlyByteBuf, Modifier> STREAM = ByteBufCodecs.registry(RecipeModifierTypes.KEY).dispatch(
            modifier -> RecipeModifierTypes.type(modifier.type), RecipeModifierTypes.Type::stream);

        JsonObject meal()
        {
            JsonObject value = new JsonObject();
            value.addProperty("type", type);
            food.ifPresent(element -> value.add("food", element));
            portions.ifPresent(element -> value.add("portions", element));
            return value;
        }
        private DataResult<Modifier> validate()
        {
            boolean ok = data.isEmpty() && (food.isEmpty() && portions.isEmpty() && (chance.isEmpty() && (SIMPLE.contains(type) && trait.isEmpty() && color.isEmpty() && temperature.isEmpty() && extra.isEmpty()
                || TRAITS.contains(type) && trait.isPresent() && color.isEmpty() && temperature.isEmpty() && extra.isEmpty()
                || type.equals("tfc:dye_leather") && trait.isEmpty() && color.isPresent() && temperature.isEmpty() && extra.isEmpty()
                || type.equals("tfc:add_heat") && trait.isEmpty() && color.isEmpty() && temperature.filter(Float::isFinite).isPresent() && extra.isEmpty()
                || type.equals("tfc:extra_products") && trait.isEmpty() && color.isEmpty() && temperature.isEmpty() && extra.isPresent())
                || type.equals("tfc:chance") && trait.isEmpty() && color.isEmpty() && temperature.isEmpty() && extra.isEmpty() && chance.filter(Float::isFinite).isPresent())
                || type.equals("tfc:meal") && trait.isEmpty() && color.isEmpty() && temperature.isEmpty() && extra.isEmpty() && chance.isEmpty()
                    && food.isPresent() && portions.isPresent() && RecipeMeal.supports(meal()));
            return ok ? DataResult.success(this) : DataResult.error(() -> "Unsupported or invalid item stack modifier: " + type);
        }
    }

    private static final Codec<RecipeOutput> OBJECT_CODEC = RecordCodecBuilder.create(i -> i.group(
        ItemStackTemplate.CODEC.optionalFieldOf("stack").forGetter(RecipeOutput::stack),
        Modifier.CODEC.listOf().fieldOf("modifiers").forGetter(RecipeOutput::modifiers)
    ).apply(i, RecipeOutput::new));
    public static final Codec<RecipeOutput> CODEC = Codec.either(ItemStackTemplate.CODEC, OBJECT_CODEC).xmap(
        value -> value.map(stack -> new RecipeOutput(Optional.of(stack), List.of()), provider -> provider),
        provider -> provider.modifiers.isEmpty() && provider.stack.isPresent() ? Either.left(provider.stack.get()) : Either.right(provider));
    public static final StreamCodec<RegistryFriendlyByteBuf, RecipeOutput> STREAM = StreamCodec.composite(
        ByteBufCodecs.optional(ItemStackTemplate.STREAM_CODEC), RecipeOutput::stack,
        Modifier.STREAM.apply(ByteBufCodecs.list()), RecipeOutput::modifiers, RecipeOutput::new);

    public RecipeOutput { modifiers = List.copyOf(modifiers); }
    static void register() { RecipeModifierTypes.bootstrap(); RecipeBowl.register(); }

    static boolean supports(JsonElement value)
    {
        if (value == null || !value.isJsonObject()) return false;
        JsonObject object = value.getAsJsonObject();
        if (!object.has("modifiers")) return stackForm(object);
        if (!object.get("modifiers").isJsonArray() || !Set.of("stack", "modifiers").containsAll(object.keySet())
            || object.has("stack") && (!object.get("stack").isJsonObject() || !stackForm(object.getAsJsonObject("stack")))) return false;
        try
        {
            for (JsonElement element : object.getAsJsonArray("modifiers"))
            {
                if (!element.isJsonObject()) return false;
                JsonObject modifier = element.getAsJsonObject();
                if (!modifier.has("type")) return false;
                String type = modifier.get("type").getAsString();
                if (SIMPLE.contains(type)) { if (!modifier.keySet().equals(Set.of("type"))) return false; }
                else if (TRAITS.contains(type))
                {
                    if (!modifier.keySet().equals(Set.of("type", "trait")) || Identifier.tryParse(modifier.get("trait").getAsString()) == null) return false;
                }
                else if (type.equals("tfc:dye_leather"))
                {
                    if (!modifier.keySet().equals(Set.of("type", "color")) || DyeColor.byName(modifier.get("color").getAsString(), null) == null) return false;
                }
                else if (type.equals("tfc:add_heat"))
                {
                    if (!modifier.keySet().equals(Set.of("type", "temperature")) || !Float.isFinite(modifier.get("temperature").getAsFloat())) return false;
                }
                else if (type.equals("tfc:meal"))
                {
                    if (!RecipeMeal.supports(modifier)) return false;
                }
                else if (type.equals("tfc:chance"))
                {
                    if (!modifier.keySet().equals(Set.of("type", "chance")) || !Float.isFinite(modifier.get("chance").getAsFloat())) return false;
                }
                else if (type.equals("tfc:extra_products"))
                {
                    if (!modifier.keySet().equals(Set.of("type", "stack")) || !modifier.get("stack").isJsonObject() || !stackForm(modifier.getAsJsonObject("stack"))) return false;
                }
                else
                {
                    final var id = Identifier.tryParse(type);
                    final var registered = id == null ? null : RecipeModifierTypes.REGISTRY.getValue(id);
                    if (registered == null) return false;
                }
            }
            return true;
        }
        catch (RuntimeException e) { return false; }
    }
    private static boolean stackForm(JsonObject value)
    {
        try { return value.has("id") && Identifier.tryParse(value.get("id").getAsString()) != null && (!value.has("count") || value.get("count").getAsInt() > 0); }
        catch (RuntimeException e) { return false; }
    }

    ItemStack apply(ItemStack input, ServerLevel level) { return applySingle(input, level, List.of(input)); }
    ItemStack applyStack(ItemStack input, ServerLevel level) { return applyInternal(input, level, List.of(input)); }
    ItemStack applySingle(ItemStack input, ServerLevel level, List<ItemStack> all) { return applyInternal(input.copyWithCount(1), level, all); }
    ItemStack preview() { return stack.map(ItemStackTemplate::create).orElse(ItemStack.EMPTY); }
    boolean producesStack()
    {
        return stack.isPresent() || !modifiers.isEmpty() && RecipeModifierTypes.type(modifiers.getFirst().type).producesStack();
    }
    boolean dependsOnInput()
    {
        return modifiers.stream().anyMatch(modifier -> RecipeModifierTypes.type(modifier.type).dependsOnInput());
    }

    private ItemStack applyInternal(ItemStack source, ServerLevel level, List<ItemStack> all)
    {
        ItemStack input = source.copy();
        ItemStack output = preview();
        if (!input.isEmpty() && !output.isEmpty()) output.setCount(output.getCount() * input.getCount());
        for (Modifier modifier : modifiers)
        {
            if (level == null && Set.of("tfc:copy_food", "tfc:copy_oldest_food", "tfc:reset_food", "tfc:add_trait", "tfc:remove_trait", "tfc:copy_heat", "tfc:add_heat", "tfc:meal").contains(modifier.type)) return ItemStack.EMPTY;
            output = RecipeModifierTypes.type(modifier.type).applier().apply(modifier, output, input, level, all);
        }
        return output;
    }

    static ItemStack applyBuiltin(Modifier modifier, ItemStack output, ItemStack input, ServerLevel level, List<ItemStack> all)
    {
        switch (modifier.type)
        {
                case "tfc:copy_input" -> output = input.copy();
                case "tfc:copy_forging_bonus" -> ForgingBonus.copy(input, output);
                case "tfc:damage_crafting_remainder" -> output = ForgingBonus.damageCraftingRemainder(input);
                case "tfc:crafting_remainder" -> output = RecipeRemainders.of(input);
                case "tfc:empty_bowl" -> output = RecipeBowl.get(input);
                case "tfc:dye_leather" -> output = DyedItemColor.applyDyes(output, List.of(modifier.color.orElseThrow()));
                case "tfc:remove_dye" -> { output = input.copy(); output.remove(DataComponents.DYED_COLOR); }
                case "tfc:copy_food" -> { if (level == null) return ItemStack.EMPTY; output = Survival.copyAge(level, input, output); }
                case "tfc:copy_oldest_food" -> { if (level == null) return ItemStack.EMPTY; output = Survival.copyAgeFromAll(CalendarSystem.playerTicks(level), all, output); }
                case "tfc:reset_food" -> { if (level == null) return ItemStack.EMPTY; output = Survival.resetFood(level, output); }
                case "tfc:round_creation_date" -> output = Survival.roundCreationDate(output);
                case "tfc:add_trait" -> { if (level == null) return ItemStack.EMPTY; output = Survival.applyTrait(level, output, modifier.trait.orElseThrow()); }
                case "tfc:remove_trait" -> { if (level == null) return ItemStack.EMPTY; output = Survival.removeTrait(level, output, modifier.trait.orElseThrow()); }
                case "tfc:copy_heat" -> {
                    if (level == null) return ItemStack.EMPTY;
                    HeatComponent heat = input.get(HeatComponent.TYPE);
                    if (heat != null || Metals.heat(input) != null)
                        HeatComponent.setTemperature(output, level, heat == null ? 0 : heat.temperature(input, CalendarSystem.playerTicks(level)));
                }
                case "tfc:add_heat" -> {
                    if (level == null) return ItemStack.EMPTY;
                    HeatComponent heat = output.get(HeatComponent.TYPE);
                    if (heat != null || Metals.heat(output) != null)
                    {
                        float current = heat == null ? 0 : heat.temperature(output, CalendarSystem.playerTicks(level));
                        HeatComponent.setTemperature(output, level, current + modifier.temperature.orElseThrow());
                    }
                }
                case "tfc:flower_cutting" -> output = FlowerCutting.grow(input);
                case "tfc:add_bait_to_rod" -> {
                    for (ItemStack ingredient : all)
                    {
                        if (FishingBait.type(ingredient) == 0) continue;
                        FishingBait.set(output, ingredient);
                        break;
                    }
                }
                case "tfc:add_glass" -> {
                    if (!output.isEmpty())
                    {
                        GlassOperations old = output.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
                        output.set(GlassOperations.TYPE, new GlassOperations(old.steps(), input.copy()));
                    }
                }
                case "tfc:add_powder" -> {
                    for (ItemStack ingredient : all)
                    {
                        Identifier operation = GlassPowder.operation(ingredient);
                        if (operation == null) continue;
                        GlassOperations glass = output.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
                        output.set(GlassOperations.TYPE, glass.append(operation));
                        break;
                    }
                }
                case "tfc:meal" -> {
                    if (level == null) return ItemStack.EMPTY;
                    output = RecipeMeal.apply(output, all, level, modifier.meal());
                }
                case "tfc:chance" -> {
                    int count = 0;
                    for (int i = 0; i < output.getCount(); i++) if (Math.random() < modifier.chance.orElseThrow()) count++;
                    output = count == 0 ? ItemStack.EMPTY : output.copyWithCount(count);
                }
                case "tfc:extra_products" -> RecipeContext.extraProduct(modifier.extra.orElseThrow().create());
                default -> throw new IllegalStateException("Unvalidated modifier: " + modifier.type);
        }
        return output;
    }
}
