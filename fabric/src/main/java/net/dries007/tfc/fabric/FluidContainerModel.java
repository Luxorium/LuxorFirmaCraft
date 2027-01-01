/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.platform.Transparency;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.joml.Matrix4fc;

/** A container mask uses the contained fluid's animated still sprite and tint. */
final class FluidContainerModel implements ItemModel
{
    record Unbaked(Identifier model) implements ItemModel.Unbaked
    {
        static final MapCodec<Unbaked> CODEC = Identifier.CODEC.fieldOf("model").xmap(Unbaked::new, Unbaked::model);
        @Override public MapCodec<Unbaked> type() { return CODEC; }
        @Override public void resolveDependencies(ResolvableModel.Resolver resolver) { resolver.markDependency(model); }
        @Override public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transform)
        {
            final var baker = context.blockModelBaker();
            final var resolved = baker.getModel(model);
            final var slots = resolved.getTopTextureSlots();
            final var geometry = resolved.bakeTopGeometry(slots, baker, BlockModelRotation.IDENTITY);
            return new FluidContainerModel(geometry.getAll(), ModelRenderProperties.fromResolvedModel(baker, resolved, slots), transform);
        }
    }

    private record FluidQuads(ItemQuads quads, boolean animated) {}
    private final ItemQuads base;
    private final List<BakedQuad> mask;
    private final ModelRenderProperties properties;
    private final Matrix4fc transform;
    private final org.joml.Vector3fc[] extents;
    private final Map<Fluid, FluidQuads> cache = new IdentityHashMap<>();

    private FluidContainerModel(List<BakedQuad> quads, ModelRenderProperties properties, Matrix4fc transform)
    {
        final List<BakedQuad> baseQuads = new ArrayList<>(), maskQuads = new ArrayList<>();
        for (BakedQuad quad : quads)
            (quad.materialInfo().tintIndex() == 1 ? maskQuads : baseQuads).add(quad);
        this.base = ItemQuads.split(baseQuads);
        this.mask = List.copyOf(maskQuads);
        this.properties = properties;
        this.transform = transform;
        this.extents = CuboidItemModelWrapper.computeExtents(quads);
    }

    @Override public void update(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver,
        ItemDisplayContext context, ClientLevel level, ItemOwner owner, int seed)
    {
        state.appendModelIdentityElement(this);
        final boolean foil = stack.hasFoil();
        layer(state, base, context, foil, -1);
        final Fluid fluid = fluid(stack, level);
        if (fluid == null && !TFCBucketsClient.filled(stack)) return;
        final int tint = TFCBucketsClient.color(stack, level);
        final FluidQuads result = fluid == null ? new FluidQuads(ItemQuads.split(mask), false) : cache.computeIfAbsent(fluid, this::bakeFluid);
        state.appendModelIdentityElement(fluid == null ? "unknown" : fluid);
        state.appendModelIdentityElement(tint);
        if (result.animated()) state.setAnimated();
        layer(state, result.quads(), context, foil, tint);
    }

    private void layer(ItemStackRenderState state, ItemQuads quads, ItemDisplayContext context, boolean foil, int tint)
    {
        if (quads.isEmpty()) return;
        final var layer = state.newLayer();
        layer.setQuads(quads);
        layer.setExtents(() -> extents);
        layer.setLocalTransform(transform);
        properties.applyToLayer(layer, context);
        layer.tintLayers().add(-1);
        layer.tintLayers().add(tint);
        if (foil) { layer.setFoilType(ItemStackRenderState.FoilType.STANDARD); state.setAnimated(); }
    }

    static Fluid fluid(ItemStack stack, ClientLevel level)
    {
        final Casting.Charge charge = stack.get(Casting.METAL);
        if (charge != null && charge.amount() > 0)
        {
            final Identifier id = level == null ? null : MetalAlloy.fluidId(charge.metal(level));
            return id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        }
        final var variant = PotteryJug.content(stack).variant();
        return variant.isBlank() ? null : variant.getFluid();
    }

    private FluidQuads bakeFluid(Fluid fluid)
    {
        final var fluidState = fluid.defaultFluidState();
        final Material.Baked target = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluidState).stillMaterial();
        final boolean luminous = fluidState.createLegacyBlock().getLightEmission() > 0;
        final List<BakedQuad> result = new ArrayList<>(mask.size());
        for (BakedQuad quad : mask)
        {
            final TextureAtlasSprite source = quad.materialInfo().sprite(), sprite = target.sprite();
            final var info = BakedQuad.MaterialInfo.of(target, Transparency.TRANSLUCENT, 1,
                quad.materialInfo().shadeDirectionOverride(), luminous ? 15 : quad.materialInfo().lightEmission());
            if (quad.direction().getAxis() == net.minecraft.core.Direction.Axis.Z)
                addMaskFaces(result, quad, source, sprite, info);
            else result.add(new BakedQuad(fluidPosition(quad.position0()), fluidPosition(quad.position1()), fluidPosition(quad.position2()), fluidPosition(quad.position3()),
                remap(quad.packedUV0(), source, sprite), remap(quad.packedUV1(), source, sprite),
                remap(quad.packedUV2(), source, sprite), remap(quad.packedUV3(), source, sprite), quad.direction(), info));
        }
        return new FluidQuads(ItemQuads.split(result), target.sprite().isAnimated());
    }

    static void addMaskFaces(List<BakedQuad> result, BakedQuad quad, TextureAtlasSprite source,
        TextureAtlasSprite target, BakedQuad.MaterialInfo info)
    {
        final var contents = source.contents();
        final int width = contents.width(), height = contents.height();
        final float[] u = new float[4], v = new float[4];
        float uMin = Float.POSITIVE_INFINITY, uMax = Float.NEGATIVE_INFINITY;
        float vMin = Float.POSITIVE_INFINITY, vMax = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < 4; i++)
        {
            u[i] = UVPair.unpackU(quad.packedUV(i)); v[i] = UVPair.unpackV(quad.packedUV(i));
            uMin = Math.min(uMin, u[i]); uMax = Math.max(uMax, u[i]);
            vMin = Math.min(vMin, v[i]); vMax = Math.max(vMax, v[i]);
        }
        if (uMax <= uMin || vMax <= vMin) return;
        int uAxis = -1, vAxis = -1;
        for (int i = 1; i < 4; i++)
        {
            if (Math.abs(v[i] - v[0]) < 1e-6f && Math.abs(u[i] - u[0]) > 1e-6f) uAxis = i;
            if (Math.abs(u[i] - u[0]) < 1e-6f && Math.abs(v[i] - v[0]) > 1e-6f) vAxis = i;
        }
        if (uAxis < 0 || vAxis < 0) return;
        final int frame = contents.getUniqueFrames().isEmpty() ? 0 : contents.getUniqueFrames().getInt(0);
        final float middleU = (uMin + uMax) / 2, middleV = (vMin + vMax) / 2;
        for (int y = 0; y < height; y++)
        {
            for (int x = 0; x < width;)
            {
                if (contents.isTransparent(frame, x, y)) { x++; continue; }
                final int first = x++;
                while (x < width && !contents.isTransparent(frame, x, y)) x++;
                final float left = uMin + (uMax - uMin) * first / width, right = uMin + (uMax - uMin) * x / width;
                final float top = vMin + (vMax - vMin) * y / height, bottom = vMin + (vMax - vMin) * (y + 1) / height;
                final org.joml.Vector3fc[] positions = new org.joml.Vector3fc[4];
                final long[] uv = new long[4];
                for (int i = 0; i < 4; i++)
                {
                    final float px = u[i] < middleU ? left : right, py = v[i] < middleV ? top : bottom;
                    positions[i] = new org.joml.Vector3f(quad.position0())
                        .fma((px - u[0]) / (u[uAxis] - u[0]), new org.joml.Vector3f(quad.position(uAxis)).sub(quad.position0()))
                        .fma((py - v[0]) / (v[vAxis] - v[0]), new org.joml.Vector3f(quad.position(vAxis)).sub(quad.position0()));
                    positions[i] = fluidPosition(positions[i]);
                    uv[i] = remap(UVPair.pack(px, py), source, target);
                }
                result.add(new BakedQuad(positions[0], positions[1], positions[2], positions[3], uv[0], uv[1], uv[2], uv[3], quad.direction(), info));
            }
        }
    }

    private static org.joml.Vector3fc fluidPosition(org.joml.Vector3fc position)
    {
        return new org.joml.Vector3f(position.x(), position.y(), .5f + (position.z() - .5f) * 1.002f);
    }

    private static long remap(long uv, TextureAtlasSprite source, TextureAtlasSprite target)
    {
        final float u = (UVPair.unpackU(uv) - source.getU0()) / (source.getU1() - source.getU0());
        final float v = (UVPair.unpackV(uv) - source.getV0()) / (source.getV1() - source.getV0());
        return UVPair.pack(target.getU(u), target.getV(v));
    }
}
