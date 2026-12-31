/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

final class WildPreyClient extends MobRenderer<WildPrey, WildPreyClient.State, WildPreyModels.Model>
{
    private final String species;
    static void register()
    {
        for (String species : WildPrey.NAMES)
        {
            EntityRendererProvider<WildPrey> provider = context -> new WildPreyClient(context, species);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(species), provider);
        }
    }
    private WildPreyClient(EntityRendererProvider.Context context, String species)
    {
        super(context, new WildPreyModels.Model(switch (species) {
            case "caribou" -> WildPreyModels.caribou().bakeRoot(); case "bongo" -> WildPreyModels.bongo().bakeRoot();
            case "gazelle" -> WildPreyModels.gazelle().bakeRoot(); case "grouse" -> WildPreyModels.grouse().bakeRoot();
            case "pheasant" -> WildPreyModels.pheasant().bakeRoot(); case "turkey" -> WildPreyModels.turkey().bakeRoot();
            case "peafowl" -> WildPreyModels.peafowl().bakeRoot(); case "boar" -> WildPreyModels.boar().bakeRoot();
            case "moose" -> WildPreyModels.moose().bakeRoot(); case "wildebeest" -> WildPreyModels.wildebeest().bakeRoot(); default -> WildPreyModels.deer().bakeRoot();
        }, species), species.equals("moose") ? 1f : WildPrey.bird(species) ? .5f : .6f);
        this.species = species;
    }
    static final class State extends LivingEntityRenderState { boolean male, running, autumn, onGround; int telegraph; float flap;
        final net.minecraft.world.entity.AnimationState attack = new net.minecraft.world.entity.AnimationState(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(WildPrey animal, State state, float partial)
    {
        super.extractRenderState(animal, state, partial);
        state.male = animal.male(); state.telegraph = animal.telegraph(); state.attack.copyFrom(animal.attackingAnimation); state.running = animal.getDeltaMovement().lengthSqr() * 80 > 1.1;
        state.onGround = animal.onGround();
        float flap = Mth.lerp(partial, animal.oldFlap, animal.flap), speed = Mth.lerp(partial, animal.oldFlapSpeed, animal.flapSpeed);
        state.flap = (Mth.sin(flap) + 1f) * speed;
        var player = Minecraft.getInstance().player;
        state.autumn = player != null && CalendarSystem.clientDate(player).map(date -> date.season(animal.blockPosition().getZ()) == CalendarDate.Season.FALL).orElse(false);
    }
    @Override public Identifier getTextureLocation(State state)
    {
        String suffix = WildPrey.bird(species) ? state.male && !state.isBaby ? "_male" : "_female"
            : species.equals("deer") && state.isBaby ? "_young" : "";
        return LFC.id("textures/entity/animal/" + species + suffix + ".png");
    }
    @Override protected void scale(State state, PoseStack pose)
    { float scale = (species.equals("moose") ? .8f : 1f) * (state.isBaby ? .7f : 1f); pose.scale(scale, scale, scale); super.scale(state, pose); }
}
