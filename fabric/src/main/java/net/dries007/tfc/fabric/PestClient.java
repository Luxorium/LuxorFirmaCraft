/* Adapted from the TFC pest renderers, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AnimationState;

final class PestClient extends MobRenderer<PestAnimal, PestClient.State, EntityModel<PestClient.State>>
{
    private final String name;

    static void register()
    {
        for (String name : PestAnimal.NAMES)
        {
            final EntityRendererProvider<PestAnimal> provider = context -> new PestClient(context, name);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(name), provider);
        }
    }
    static final class State extends LivingEntityRenderState
    {
        final AnimationState walking = new AnimationState(), sniffing = new AnimationState(), searching = new AnimationState(), eating = new AnimationState(), dragging = new AnimationState();
        float stride;
    }
    private PestClient(EntityRendererProvider.Context context, String name) { super(context, model(name), .2f); this.name = name; }
    private static EntityModel<State> model(String name)
    {
        return switch (name) {
            case "rat" -> new WildModelRat(WildModelRat.createBodyLayer().bakeRoot());
            case "lemming" -> new WildModelLemming(WildModelLemming.createBodyLayer().bakeRoot());
            case "mongoose" -> new WildModelMongoose(WildModelMongoose.createBodyLayer().bakeRoot());
            default -> new WildModelJerboa(WildModelJerboa.createBodyLayer().bakeRoot());
        };
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(PestAnimal pest, State state, float partial)
    {
        super.extractRenderState(pest, state, partial);
        state.walking.copyFrom(pest.walking); state.sniffing.copyFrom(pest.sniffing); state.searching.copyFrom(pest.searching);
        state.eating.copyFrom(pest.eating); state.dragging.copyFrom(pest.dragging);
        state.stride = Math.min((float) pest.getDeltaMovement().lengthSqr() * 80f, 8f);
    }
    @Override public Identifier getTextureLocation(State state)
    {
        return LFC.id("textures/entity/animal/" + name + (name.equals("rat") && state.isBaby ? "_young" : "") + ".png");
    }
    @Override protected void scale(State state, PoseStack pose) { if (state.isBaby) pose.scale(.7f, .7f, .7f); super.scale(state, pose); }
}
