/* Adapted from the TFC amphibian renderers, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AnimationState;

final class WildlifeClient extends MobRenderer<AmphibiousAnimals, WildlifeClient.State, EntityModel<WildlifeClient.State>>
{
    private final Identifier texture;
    static final class State extends LivingEntityRenderState { final AnimationState hiding = new AnimationState(); boolean water, ground, dead; }

    static void register()
    {
        for (String name : AmphibiousAnimals.NAMES)
        {
            EntityRendererProvider<AmphibiousAnimals> provider = context -> new WildlifeClient(context, name);
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(name), provider);
        }
        vanilla("seat", NoopRenderer::new); vanilla("rope_knot", LeashKnotRenderer::new);
        EntityRendererProvider<GlowArrow> arrow = context -> new ArrowRenderer<GlowArrow, net.minecraft.client.renderer.entity.state.ArrowRenderState>(context) {
            @Override protected Identifier getTextureLocation(net.minecraft.client.renderer.entity.state.ArrowRenderState state) { return LFC.id("textures/entity/projectiles/glow_arrow.png"); }
            @Override public net.minecraft.client.renderer.entity.state.ArrowRenderState createRenderState() { return new net.minecraft.client.renderer.entity.state.ArrowRenderState(); }
            @Override protected int getBlockLightLevel(GlowArrow glowing, net.minecraft.core.BlockPos pos) { return 15; }
        };
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id("glow_arrow"), arrow);
        vanilla("fox", FoxRenderer::new); vanilla("panda", PandaRenderer::new); vanilla("ocelot", OcelotRenderer::new);
        vanilla("frog", FrogRenderer::new); vanilla("armadillo", ArmadilloRenderer::new); vanilla("rabbit", RabbitRenderer::new);
    }
    private static <T extends net.minecraft.world.entity.Entity> void vanilla(String name, EntityRendererProvider<T> provider)
    {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id(name), provider);
    }
    private WildlifeClient(EntityRendererProvider.Context context, String name)
    {
        super(context, model(name), .3f); texture = LFC.id("textures/entity/animal/" + (name.equals("leopard_seal") ? "seal" : name) + ".png");
    }
    private static EntityModel<State> model(String name)
    {
        return switch (name) {
            case "leopard_seal" -> new WildModelLeopardSeal(WildModelLeopardSeal.createBodyLayer().bakeRoot());
            case "turtle" -> new WildModelTurtle(WildModelTurtle.createBodyLayer().bakeRoot());
            default -> new WildModelPondTurtle(WildModelPondTurtle.createBodyLayer().bakeRoot());
        };
    }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(AmphibiousAnimals animal, State state, float partial)
    {
        super.extractRenderState(animal, state, partial); state.hiding.copyFrom(animal.hiding); state.water = animal.isInWater(); state.ground = animal.onGround(); state.dead = animal.playingDead();
    }
    @Override public Identifier getTextureLocation(State state) { return texture; }
    @Override protected void scale(State state, PoseStack pose) { if (state.isBaby) pose.scale(.7f, .7f, .7f); super.scale(state, pose); }
}
