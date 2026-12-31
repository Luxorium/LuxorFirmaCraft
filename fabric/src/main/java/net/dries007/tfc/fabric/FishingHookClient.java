/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.FishingHookRenderer;
import net.minecraft.client.renderer.entity.state.FishingHookRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemDisplayContext;

final class FishingHookClient extends FishingHookRenderer
{
    static void register()
    {
        EntityRendererProvider<FishingHook> provider=FishingHookClient::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("fishing_bobber"),provider);
    }
    static final class State extends FishingHookRenderState { final ItemStackRenderState bait=new ItemStackRenderState(); }
    private final ItemModelResolver models;
    FishingHookClient(EntityRendererProvider.Context context) { super(context); models=context.getItemModelResolver(); }
    @Override public State createRenderState() { return new State(); }
    @Override public void extractRenderState(FishingHook hook,FishingHookRenderState raw,float partial)
    {
        super.extractRenderState(hook,raw,partial);
        State state=(State)raw; state.bait.clear();
        if (hook instanceof PortFishingHook fishing && hook.getPlayerOwner()!=null && !fishing.bait().isEmpty())
            models.updateForNonLiving(state.bait,fishing.bait(),ItemDisplayContext.FIXED,hook);
    }
    @Override public void submit(FishingHookRenderState raw,PoseStack pose,SubmitNodeCollector collector,CameraRenderState camera)
    {
        State state=(State)raw;
        if (!state.bait.isEmpty())
        {
            pose.pushPose(); pose.translate(0,-.05,0); pose.scale(.5f,.5f,.5f); pose.rotate(camera.orientation); pose.rotateDegrees(Axis.YP,180f);
            state.bait.submit(pose,collector,state.lightCoords,OverlayTexture.NO_OVERLAY,0); pose.popPose();
        }
        super.submit(raw,pose,collector,camera);
    }
}
