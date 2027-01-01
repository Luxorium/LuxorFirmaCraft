/* Licensed under the EUPL, Version 1.2. Source TFC trapezoidal ingot model. */
package net.dries007.tfc.fabric;

import java.util.Set;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

final class IngotPilesClient implements BlockEntityRenderer<IngotPiles.Data, IngotPilesClient.State>
{
    private static final Set<String> TEXTURES = Set.of("bismuth", "bismuth_bronze", "black_bronze", "black_steel", "blue_steel", "brass", "bronze", "cast_iron", "copper", "gold", "high_carbon_black_steel", "high_carbon_blue_steel", "high_carbon_red_steel", "high_carbon_steel", "nickel", "pig_iron", "red_steel", "rose_gold", "silver", "steel", "sterling_silver", "tin", "weak_blue_steel", "weak_red_steel", "weak_steel", "wrought_iron", "zinc");
    static void register()
    {
        BlockEntityRendererProvider<IngotPiles.Data, State> provider = IngotPilesClient::new;
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, LFC.id("ingot_pile"), provider);
    }
    IngotPilesClient(BlockEntityRendererProvider.Context context) {}
    static final class State extends BlockEntityRenderState
    { final Identifier[] textures = new Identifier[64]; int count; boolean doubled; }
    @Override public State createRenderState() { return new State(); }
    static String metal(ItemStack stack, boolean doubled)
    {
        if (stack.isEmpty()) return "unknown";
        final String prefix = doubled ? "double_ingots/" : "ingots/";
        final var excluded = net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER.excludedMetalTagNames.get();
        return stack.getItem().builtInRegistryHolder().tags().map(tag -> tag.location())
            .filter(id -> id.getNamespace().equals("c") && id.getPath().startsWith(prefix) && !excluded.contains(id.getPath()))
            .map(id -> id.getPath().substring(prefix.length())).filter(name -> !name.contains("/"))
            .filter(name -> TEXTURES.contains(name) || net.minecraft.client.Minecraft.getInstance().getResourceManager()
                .getResource(LFC.id("textures/block/metal/smooth/" + name + ".png")).isPresent())
            .sorted().findFirst().orElse("unknown");
    }
    @Override public void extractRenderState(IngotPiles.Data pile, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay)
    {
        BlockEntityRenderer.super.extractRenderState(pile, state, partial, camera, overlay);
        state.doubled = pile.getBlockState().getBlock() instanceof IngotPiles.Double;
        if (!(pile.getBlockState().getBlock() instanceof IngotPiles.Pile block)) { state.count = 0; return; }
        state.count = pile.getBlockState().getValue(block.count());
        var resolved = new java.util.IdentityHashMap<net.minecraft.world.item.Item, Identifier>();
        for (int i = 0; i < state.count; i++)
        {
            ItemStack stack = i < pile.entries.size() ? pile.entries.get(i) : ItemStack.EMPTY;
            state.textures[i] = resolved.computeIfAbsent(stack.getItem(), ignored ->
                LFC.id("textures/block/metal/smooth/" + metal(stack, state.doubled) + ".png"));
        }
    }
    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera)
    {
        final int perRow = state.doubled ? 3 : 4, perLayer = perRow * 2, light = state.lightCoords;
        final boolean doubled = state.doubled;
        for (int i = 0; i < state.count; i++)
        {
            final int layer = i / perLayer;
            final boolean odd = (layer & 1) == 0;
            float x = (i % perRow) * (doubled ? .33f : .25f);
            float y = layer * (doubled ? 1f / 6 : .125f);
            float z = i % perLayer >= perRow ? .5f : 0;
            pose.pushPose();
            if (odd) { pose.translate(.5, 0, .5); pose.rotateDegrees(Axis.YP, 90); pose.translate(-.5, 0, -.5); }
            pose.translate(x, y, z);
            collector.submitCustomGeometry(pose, RenderTypes.entityCutout(state.textures[i]),
                (matrix, buffer) -> ingot(matrix, buffer, light, doubled, odd));
            pose.popPose();
        }
    }
    private static void ingot(PoseStack.Pose pose, VertexConsumer out, int light, boolean doubled, boolean invert)
    {
        float scale = .03125f, px = scale * .5f, pz = scale * .5f;
        float xx = scale * (px + (doubled ? 10 : 7)), zz = scale * (pz + 15);
        float qx = px + scale, qX = xx - scale, qz = pz + scale, qZ = zz - scale;
        float top = scale * (doubled ? 5 : 4), xp = (doubled ? 10 : 7) / 16f, yp = (doubled ? 5 : 4) / 16f, zp = 15 / 16f;
        float[][] x = {
            {px,0,pz,0,1,1},{px,0,zz,1,1,1},{qx,top,qZ,1,0,1},{qx,top,qz,0,0,1},
            {xx,0,zz,1,0,-1},{xx,0,pz,0,0,-1},{qX,top,qz,0,1,-1},{qX,top,qZ,1,1,-1}};
        float[][] y = {
            {qx,top,qz,0,1,1},{qx,top,qZ,1,1,1},{qX,top,qZ,1,0,1},{qX,top,qz,0,0,1},
            {px,0,zz,1,0,-1},{px,0,pz,0,0,-1},{xx,0,pz,0,1,-1},{xx,0,zz,1,1,-1}};
        float[][] z = {
            {xx,0,pz,0,1,1},{px,0,pz,1,1,1},{qx,top,qz,1,0,1},{qX,top,qz,0,0,1},
            {px,0,zz,1,0,-1},{xx,0,zz,0,0,-1},{qX,top,qZ,0,1,-1},{qx,top,qZ,1,1,-1}};
        MechanicalGeometry.quads(pose,out,light,x,zp,yp,invert?0:1,0,invert?1:0,true);
        MechanicalGeometry.quads(pose,out,light,y,zp,xp,0,1,0,true);
        MechanicalGeometry.quads(pose,out,light,z,xp,yp,invert?1:0,0,invert?0:1,true);
    }
}
