/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.Transparency;
import com.mojang.math.Quadrant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3x2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

final class FieldGuideBlockModel
{
    private record Key(String specification, int rotation, int visibleFaces, int tint) {}
    private final Map<Key, TrackingItemStackRenderState> cache = new HashMap<>();
    private BlockStateModelSet modelSet;

    boolean draw(GuiGraphicsExtractor gui, String specification, int rotation, int visibleFaces)
    {
        if (visibleFaces == 0) return true;
        final Minecraft client = Minecraft.getInstance();
        final BlockStateModelSet current = client.getModelManager().getBlockStateModelSet();
        if (current != modelSet)
        {
            cache.clear();
            modelSet = current;
        }
        final Key key = new Key(specification, rotation, visibleFaces, fluidTint(specification));
        final TrackingItemStackRenderState state = cache.computeIfAbsent(key, this::bake);
        if (state == null) return false;
        gui.guiRenderState.addItem(new GuiItemRenderState(new Matrix3x2f(gui.pose()), state, -8, -8, gui.scissorStack.peek()));
        return true;
    }

    private TrackingItemStackRenderState bake(Key key)
    {
        final String value = key.specification();
        final int bracket = value.indexOf('[');
        final String rawId = bracket < 0 ? value : value.substring(0, bracket);
        final boolean isTag = rawId.startsWith("#");
        final Identifier id = Identifier.tryParse(isTag ? rawId.substring(1) : rawId);
        if (id == null) return null;
        final var block = isTag ? BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, id))
            .flatMap(group -> group.stream().findFirst()).map(holder -> holder.value()).orElse(null)
            : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) return null;
        BlockState state = block.defaultBlockState();
        if (bracket >= 0 && value.endsWith("]"))
        {
            final Map<String, String> properties = new HashMap<>();
            for (String part : value.substring(bracket + 1, value.length() - 1).split(","))
            {
                final String[] pair = part.split("=", 2);
                if (pair.length == 2) properties.put(pair[0].trim(), pair[1].trim());
            }
            state = new BlockItemStateProperties(properties).apply(state);
        }
        final List<BakedQuad> quads = new ArrayList<>();
        final Material.Baked particle;
        final var fluidState = state.getFluidState();
        if (!fluidState.isEmpty())
        {
            final var fluidModel = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluidState);
            particle = fluidModel.stillMaterial();
            final var info = BakedQuad.MaterialInfo.of(particle, Transparency.TRANSLUCENT, 0, null, 0);
            final ModelBaker.Interner interner = new ModelBaker.Interner() {
                public Vector3fc vector(Vector3fc vector) { return vector; }
                public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo material) { return material; }
            };
            final var uv = new CuboidFace.UVs(0, 0, 16, 16);
            final float height = Math.clamp(fluidState.getOwnHeight(), 0f, 1f) * 16;
            for (Direction side : Direction.values())
                if ((key.visibleFaces() & (1 << side.ordinal())) != 0)
                    quads.add(FaceBakery.bakeQuad(interner, new Vector3f(), new Vector3f(16, height, 16), uv,
                        Quadrant.R0, info, side, BlockModelRotation.IDENTITY, null));
        }
        else
        {
            final var model = modelSet.get(state);
            if (model == modelSet.missingModel()) return null;
            particle = model.particleMaterial();
            final List<BlockStateModelPart> parts = new ArrayList<>();
            model.collectParts(RandomSource.create(42), parts);
            for (BlockStateModelPart part : parts)
            {
                quads.addAll(part.getQuads(null));
                for (Direction side : Direction.values()) quads.addAll(part.getQuads(side));
            }
        }
        if (quads.isEmpty()) return null;
        final TrackingItemStackRenderState result = new TrackingItemStackRenderState();
        result.clear();
        result.appendModelIdentityElement(List.of("tfc:guide_block", state, key.rotation(), key.visibleFaces(), key.tint(), modelSet));
        if (quads.stream().anyMatch(quad -> quad.materialInfo().sprite().isAnimated())) result.setAnimated();
        final var layer = result.newLayer();
        layer.setQuads(ItemQuads.split(quads));
        layer.setParticleMaterial(particle);
        layer.setUsesBlockLight(true);
        layer.setItemTransform(new ItemTransform(new Vector3f(30, 315 - 90 * key.rotation(), 0), new Vector3f(), new Vector3f(0.625f)));
        int maxTint = -1;
        for (BakedQuad quad : quads) maxTint = Math.max(maxTint, quad.materialInfo().tintIndex());
        final var colors = Minecraft.getInstance().getBlockColors();
        for (int i = 0; i <= maxTint; i++)
        {
            final var source = !fluidState.isEmpty() ? Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluidState).tintSource()
                : colors.getTintSource(state, i);
            layer.tintLayers().add(!fluidState.isEmpty() ? key.tint() : source == null ? -1 : source.color(state));
        }
        return result;
    }

    private static int fluidTint(String specification)
    {
        final String raw = specification.split("\\[", 2)[0];
        final Identifier id = Identifier.tryParse(raw);
        if (id == null) return -1;
        final var block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) return -1;
        final BlockState state = block.defaultBlockState();
        final var fluid = state.getFluidState();
        if (fluid.isEmpty()) return -1;
        final Minecraft client = Minecraft.getInstance();
        final var source = client.getModelManager().getFluidStateModelSet().get(fluid).tintSource();
        if (source == null) return -1;
        int tint = client.level != null && client.player != null
            ? source.colorInWorld(state, client.level, client.player.blockPosition()) : source.color(state);
        if (tint == -1 && fluid.is(net.minecraft.tags.FluidTags.WATER)) tint = 0x3f76e4;
        return 0xff000000 | (tint & 0xffffff);
    }
}
