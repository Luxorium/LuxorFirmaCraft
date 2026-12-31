/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

final class BisonClient extends MobRenderer<Bison, BisonClient.State, BisonModel>
{
    private static final ModelLayerLocation LAYER = new ModelLayerLocation(LFC.id("bison"), "main");
    private static final Identifier TEXTURE = LFC.id("textures/entity/animal/bison.png");

    static void register()
    {
        ModelLayerRegistry.registerModelLayer(LAYER, BisonModel::createBodyLayer);
        final EntityRendererProvider<Bison> provider = BisonClient::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, LFC.id("bison"), provider);
    }

    private BisonClient(EntityRendererProvider.Context context)
    {
        super(context, new BisonModel(context.bakeLayer(LAYER)), 0.3f);
    }

    static final class State extends LivingEntityRenderState
    {
        boolean running;
        int telegraph;
    }

    @Override public State createRenderState() { return new State(); }
    @Override public Identifier getTextureLocation(State state) { return TEXTURE; }

    @Override public void extractRenderState(Bison entity, State state, float partialTick)
    {
        super.extractRenderState(entity, state, partialTick);
        state.running = entity.getDeltaMovement().lengthSqr() * 80 > 1;
        state.telegraph = entity.telegraph();
    }

    @Override protected void scale(State state, PoseStack pose)
    {
        if (state.isBaby) pose.scale(0.7f, 0.7f, 0.7f);
        super.scale(state, pose);
    }
}
