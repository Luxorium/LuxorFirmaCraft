/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

final class HerdClient extends MobRenderer<HerdAnimal, HerdClient.State, HerdModels.Model>
{
    private final String species;
    static void register()
    {
        for (String species : HerdAnimal.NAMES)
        {
            EntityRendererProvider<HerdAnimal> provider = ctx -> new HerdClient(ctx, species);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(species), provider);
        }
    }
    private HerdClient(EntityRendererProvider.Context context, String species)
    {
        super(context, new HerdModels.Model((switch (species) { case "yak" -> HerdModels.yak(); case "sheep" -> HerdModels.sheep(); case "alpaca" -> HerdModels.alpaca(); case "goat" -> HerdModels.goat(); case "pig" -> HerdModels.pig(); case "musk_ox" -> HerdModels.muskOx(); default -> HerdModels.cow(); }).bakeRoot(), species), .3f);
        this.species = species;
    }
    static final class State extends LivingEntityRenderState { boolean male, old, wool; float geneticScale; }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(HerdAnimal animal, State state, float partial)
    {
        super.extractRenderState(animal, state, partial); state.male = animal.male(); state.old = animal.old(); state.wool = animal.hasWool();
        state.geneticScale = Mth.clampedMap(animal.geneticSize(), 1, 32, .9f, 1.1f);
    }
    @Override public Identifier getTextureLocation(State state) { return LFC.id("textures/entity/animal/" + species + (state.old ? "_old" : "_young") + ".png"); }
    @Override protected void scale(State state, PoseStack pose)
    { float scale = state.geneticScale * (state.isBaby ? 1f / 1.8f : 1f); pose.scale(scale, scale, scale); super.scale(state, pose); }
}
