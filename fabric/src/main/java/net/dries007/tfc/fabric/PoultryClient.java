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

final class PoultryClient extends MobRenderer<Poultry, PoultryClient.State, PoultryModels.Model>
{
    private final String species;
    static void register()
    {
        for (String species : Poultry.NAMES)
        {
            EntityRendererProvider<Poultry> provider = context -> new PoultryClient(context, species);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(species), provider);
        }
    }
    private PoultryClient(EntityRendererProvider.Context context, String species)
    {
        super(context, new PoultryModels.Model(switch (species) {
            case "duck" -> PoultryModels.duck().bakeRoot();
            case "quail" -> PoultryModels.quail().bakeRoot();
            default -> PoultryModels.chicken().bakeRoot();
        }, species), .3f);
        this.species = species;
    }
    static final class State extends LivingEntityRenderState { boolean male, old, onGround; float flap, geneticScale; }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(Poultry bird, State state, float partial)
    {
        super.extractRenderState(bird, state, partial);
        state.male = bird.male(); state.old = bird.old(); state.onGround = bird.onGround();
        float flap = Mth.lerp(partial, bird.oldFlap, bird.flap), speed = Mth.lerp(partial, bird.oldFlapSpeed, bird.flapSpeed);
        state.flap = (Mth.sin(flap) + 1f) * speed;
        state.geneticScale = Mth.clampedMap(bird.geneticSize(), 1, 32, .9f, 1.1f);
    }
    @Override public Identifier getTextureLocation(State state)
    {
        String name = switch (species) {
            case "duck" -> state.isBaby ? "duckling" : state.male ? "drake" : "duck";
            case "quail" -> state.isBaby ? "quail_chick" : state.male ? "quail_male" : "quail";
            default -> state.isBaby ? "chick" : state.male ? "rooster" : "chicken";
        };
        return LFC.id("textures/entity/animal/" + name + (state.isBaby ? "" : state.old ? "_old" : "_young") + ".png");
    }
    @Override protected void scale(State state, PoseStack pose)
    {
        float scale = state.geneticScale * (state.isBaby ? 1f / 1.8f : 1f);
        pose.scale(scale, scale, scale); super.scale(state, pose);
    }
}
