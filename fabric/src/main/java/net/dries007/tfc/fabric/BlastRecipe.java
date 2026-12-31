/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategories;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;

record BlastRecipe(FluidSpec fluid,String catalyst,FluidResult result) implements Recipe<SingleRecipeInput>
{
    record FluidSpec(String fluid,int amount)
    {
        static final Codec<FluidSpec> CODEC=RecordCodecBuilder.create(i->i.group(Codec.STRING.fieldOf("fluid").forGetter(FluidSpec::fluid),Codec.intRange(1,Integer.MAX_VALUE).fieldOf("amount").forGetter(FluidSpec::amount)).apply(i,FluidSpec::new));
        boolean matches(Fluid value)
        {
            boolean tag=fluid.startsWith("#"); Identifier id=Identifier.tryParse(tag?fluid.substring(1):fluid);
            return id!=null && (tag?value.defaultFluidState().is(TagKey.create(Registries.FLUID,id)):id.equals(BuiltInRegistries.FLUID.getKey(value)));
        }
    }
    record FluidResult(String id,int amount)
    {
        static final Codec<FluidResult> CODEC=RecordCodecBuilder.create(i->i.group(Codec.STRING.fieldOf("id").forGetter(FluidResult::id),Codec.intRange(1,Integer.MAX_VALUE).fieldOf("amount").forGetter(FluidResult::amount)).apply(i,FluidResult::new));
    }
    private static final Codec<String> JSON=Codec.PASSTHROUGH.xmap(d->d.convert(JsonOps.INSTANCE).getValue().toString(),s->new Dynamic<>(JsonOps.INSTANCE,JsonParser.parseString(s)));
    static final MapCodec<BlastRecipe> CODEC=RecordCodecBuilder.mapCodec(i->i.group(FluidSpec.CODEC.fieldOf("fluid").forGetter(BlastRecipe::fluid),JSON.fieldOf("catalyst").forGetter(BlastRecipe::catalyst),FluidResult.CODEC.fieldOf("result").forGetter(BlastRecipe::result)).apply(i,BlastRecipe::new));
    static final RecipeType<BlastRecipe> TYPE=new RecipeType<>(){};
    private static final RecipeSerializer<BlastRecipe> SERIALIZER=new RecipeSerializer<>(CODEC,ByteBufCodecs.fromCodecWithRegistriesTrusted(CODEC.codec()));
    static void register() { Registry.register(BuiltInRegistries.RECIPE_TYPE,LFC.id("blast_furnace"),TYPE); Registry.register(BuiltInRegistries.RECIPE_SERIALIZER,LFC.id("blast_furnace"),SERIALIZER); }
    boolean catalyst(ItemStack stack,ServerLevel level) { return RecipeIngredient.matches(JsonParser.parseString(catalyst),stack,level); }
    static Optional<BlastRecipe> forFluid(ServerLevel level,Fluid fluid)
    { return level.recipeAccess().getRecipes().stream().map(h->h.value()).filter(r->r instanceof BlastRecipe).map(r->(BlastRecipe)r).filter(r->r.fluid.matches(fluid)).findFirst(); }
    static Optional<BlastRecipe> forItem(ServerLevel level,ItemStack stack)
    {
        var h=level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,new FirepitHeatingRecipe.Input(stack),level).map(r->r.value()).orElse(null);
        Identifier id=h==null?null:Identifier.tryParse(h.output().fluid()); Fluid fluid=id==null?null:BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        return fluid==null?Optional.empty():forFluid(level,fluid);
    }
    @Override public boolean matches(SingleRecipeInput input,Level level) { return level instanceof ServerLevel server && forItem(server,input.item()).filter(this::equals).isPresent(); }
    @Override public ItemStack assemble(SingleRecipeInput input) { return ItemStack.EMPTY; }
    @Override public RecipeSerializer<BlastRecipe> getSerializer() { return SERIALIZER; }
    @Override public RecipeType<BlastRecipe> getType() { return TYPE; }
    @Override public boolean isSpecial() { return true; }
    @Override public boolean showNotification() { return false; }
    @Override public String group() { return ""; }
    @Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
    @Override public RecipeBookCategory recipeBookCategory() { return RecipeBookCategories.CRAFTING_MISC; }
}
