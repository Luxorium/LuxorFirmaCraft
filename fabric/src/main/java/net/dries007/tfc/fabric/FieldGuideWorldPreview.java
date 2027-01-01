/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Client-only placement guide. Never modifies the level or sends a placement packet. */
final class FieldGuideWorldPreview
{
    private record Cell(int x, int y, int z, String specification, String matcher) {}
    private record RenderCell(BlockPos pos, List<BlockStateModelPart> model, int color, boolean airObstruction) {}
    private record FluidPart(List<net.minecraft.client.resources.model.geometry.BakedQuad> quads,
        net.minecraft.client.resources.model.sprite.Material.Baked particle) implements BlockStateModelPart
    {
        @Override public List<net.minecraft.client.resources.model.geometry.BakedQuad> getQuads(Direction face) { return face == null ? quads : List.of(); }
        @Override public boolean useAmbientOcclusion() { return false; }
        @Override public net.minecraft.client.resources.model.sprite.Material.Baked particleMaterial() { return particle; }
        @Override public int materialFlags() { return 0; }
    }
    private record Selection(ClientLevel level, List<Cell> cells, int rotation, boolean anchorAir) {}
    private record ModelKey(BlockState state, BlockPos position) {}
    private static volatile Selection selection;
    private static volatile BlockPos anchor;
    private static volatile List<RenderCell> snapshot = List.of();
    // Accessed only during level extraction; reset when the model set, selection or origin changes.
    private static final java.util.Map<ModelKey, List<BlockStateModelPart>> MODELS = new java.util.HashMap<>();
    private static Object cachedModels, cachedSelection;
    private static BlockPos cachedOrigin;

    static void register()
    {
        Salad.suppressClientUse = () -> selection != null;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (selection != null && (client.level == null || client.level != selection.level())) clear();
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() || selection == null || level != selection.level() || hand != InteractionHand.MAIN_HAND)
                return InteractionResult.PASS;
            // Fabric forwards consuming results to the server; FAIL cancels this local-only control without a use packet.
            if (player.isShiftKeyDown()) { clear(); return InteractionResult.FAIL; }
            if (anchor == null) { anchor = origin(hit, selection.anchorAir()).immutable(); return InteractionResult.FAIL; }
            return InteractionResult.PASS;
        });
        HudElementRegistry.addLast(LFC.id("guide_multiblock_preview"), gui -> {
            final Minecraft client = Minecraft.getInstance();
            if (selection == null || client.gui.screen() != null || client.gui.hud.isHidden()) return;
            final Component hint = Component.translatable(anchor == null ? "tfc.fabric.guide.preview" : "tfc.fabric.guide.close",
                client.options.keyUse.getTranslatedKeyMessage(), client.options.keyShift.getTranslatedKeyMessage());
            int y = 14;
            for (var line : client.font.split(hint, Math.max(80, gui.guiWidth() - 20)))
            {
                gui.centeredText(client.font, line, gui.guiWidth() / 2, y, 0xffffffff);
                y += client.font.lineHeight;
            }
        });
        LevelExtractionEvents.END_EXTRACTION.register(context -> extract(context.level()));
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            final var camera = context.levelState().cameraRenderState.pos;
            if (camera == null) return;
            final var pose = context.poseStack();
            for (RenderCell cell : snapshot)
            {
                pose.pushPose();
                pose.translate(cell.pos().getX() - camera.x, cell.pos().getY() - camera.y, cell.pos().getZ() - camera.z);
                if (cell.airObstruction())
                    context.submitNodeCollector().submitShapeOutline(pose, net.minecraft.world.phys.shapes.Shapes.block(),
                        RenderTypes.linesTranslucent(), cell.color(), 2f, false);
                else context.submitNodeCollector().submitBlockModel(pose, RenderTypes.translucentMovingBlock(), cell.model(),
                    new int[]{-1, -1, -1, -1}, 0x00f000f0, OverlayTexture.NO_OVERLAY, cell.color());
                pose.popPose();
            }
        });
    }

    static void start(JsonObject frame, int rotation)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.level == null || !frame.has("pattern") || !frame.has("mapping")) return;
        final JsonArray layers = frame.getAsJsonArray("pattern");
        final JsonObject mapping = frame.getAsJsonObject("mapping");
        final JsonObject matchers = frame.has("matchers") && frame.get("matchers").isJsonObject() ? frame.getAsJsonObject("matchers") : new JsonObject();
        int ax = 0, ay = 0, az = 0;
        boolean found = false;
        for (int layer = 0; layer < layers.size() && !found; layer++)
        {
            final JsonArray rows = layers.get(layer).getAsJsonArray();
            for (int row = 0; row < rows.size(); row++)
            {
                int col = rows.get(row).getAsString().indexOf('0');
                if (col >= 0) { ax = col; ay = layer; az = row; found = true; break; }
            }
        }
        final List<Cell> cells = new ArrayList<>();
        for (int layer = 0; layer < layers.size(); layer++)
        {
            final JsonArray rows = layers.get(layer).getAsJsonArray();
            for (int row = 0; row < rows.size(); row++)
            {
                final String line = rows.get(row).getAsString();
                for (int col = 0; col < line.length(); col++)
                {
                    final String key = String.valueOf(line.charAt(col));
                    if (!mapping.has(key) || !mapping.get(key).isJsonPrimitive()) continue;
                    final String value = mapping.get(key).getAsString();
                    if (value.isBlank()) continue;
                    cells.add(new Cell(col - ax, ay - layer, row - az, value, FieldGuideBook.text(matchers, key)));
                }
            }
        }
        if (cells.isEmpty()) return;
        final String anchorValue = FieldGuideBook.text(mapping, "0");
        selection = new Selection(client.level, List.copyOf(cells), Math.floorMod(rotation, 4), isAir(anchorValue));
        anchor = null;
        snapshot = List.of();
        client.gui.setScreen(null);
    }

    private static void extract(ClientLevel level)
    {
        final Selection selected = selection;
        final Minecraft client = Minecraft.getInstance();
        if (selected == null || selected.level() != level || client.player == null) { snapshot = List.of(); return; }
        final BlockPos origin = anchor != null ? anchor : client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
            ? origin(hit, selected.anchorAir()) : null;
        if (origin == null) { snapshot = List.of(); return; }
        final Rotation rotation = switch (selected.rotation()) {
            case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; case 3 -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE;
        };
        final List<RenderCell> cells = new ArrayList<>();
        final var models = client.getModelManager().getBlockStateModelSet();
        if (cachedModels != models || cachedSelection != selected || !origin.equals(cachedOrigin))
        {
            MODELS.clear(); cachedModels = models; cachedSelection = selected; cachedOrigin = origin.immutable();
        }
        for (Cell cell : selected.cells())
        {
            final BlockPos relative = new BlockPos(cell.x(), cell.y(), cell.z()).rotate(rotation);
            final BlockPos pos = origin.offset(relative);
            if (!level.isLoaded(pos)) continue;
            final BlockState actual = level.getBlockState(pos);
            if (isAir(cell.specification()))
            {
                if (!actual.isAir()) cells.add(new RenderCell(pos, List.of(), 0xffff5050, true));
                continue;
            }
            final BlockState expected = resolve(cell.specification());
            if (expected == null) continue;
            final BlockState target = expected.rotate(rotation);
            if (matches(cell.specification(), cell.matcher(), target, actual)) continue;
            final List<BlockStateModelPart> parts = MODELS.computeIfAbsent(new ModelKey(target, pos.immutable()), key -> {
                if (!key.state().getFluidState().isEmpty()) return List.of(fluidPart(key.state()));
                final var model = models.get(key.state());
                if (model == models.missingModel()) return List.of();
                final List<BlockStateModelPart> result = new ArrayList<>();
                model.collectParts(RandomSource.create(key.position().asLong()), result);
                return List.copyOf(result);
            });
            int color = target.getFluidState().is(net.minecraft.tags.FluidTags.WATER) ? 0x883f76e4 : 0x88ffffff;
            if (!actual.isAir() && !actual.canBeReplaced()) color = 0x88ff8888;
            if (!parts.isEmpty()) cells.add(new RenderCell(pos, parts, color, false));
        }
        snapshot = List.copyOf(cells);
    }

    private static BlockStateModelPart fluidPart(BlockState block)
    {
        final var state = block.getFluidState();
        final var material = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state).stillMaterial();
        final var info = net.minecraft.client.resources.model.geometry.BakedQuad.MaterialInfo.of(material,
            com.mojang.blaze3d.platform.Transparency.TRANSLUCENT, -1, null, 0);
        final net.minecraft.client.resources.model.ModelBaker.Interner interner = new net.minecraft.client.resources.model.ModelBaker.Interner() {
            public org.joml.Vector3fc vector(org.joml.Vector3fc value) { return value; }
            public net.minecraft.client.resources.model.geometry.BakedQuad.MaterialInfo materialInfo(net.minecraft.client.resources.model.geometry.BakedQuad.MaterialInfo value) { return value; }
        };
        final List<net.minecraft.client.resources.model.geometry.BakedQuad> quads = new ArrayList<>();
        final var uv = new net.minecraft.client.resources.model.cuboid.CuboidFace.UVs(0, 0, 16, 16);
        final float height = Math.clamp(state.getOwnHeight(), 0f, 1f) * 16;
        for (Direction side : Direction.values())
            quads.add(net.minecraft.client.resources.model.cuboid.FaceBakery.bakeQuad(interner, new org.joml.Vector3f(),
                new org.joml.Vector3f(16, height, 16), uv, com.mojang.math.Quadrant.R0, info, side,
                net.minecraft.client.renderer.block.dispatch.BlockModelRotation.IDENTITY, null));
        return new FluidPart(List.copyOf(quads), material);
    }

    private static boolean isAir(String value)
    {
        return value.equalsIgnoreCase("air") || value.equalsIgnoreCase("minecraft:air");
    }

    private static BlockPos origin(BlockHitResult hit, boolean anchorAir)
    {
        return anchorAir ? hit.getBlockPos().relative(hit.getDirection()) : hit.getBlockPos();
    }

    static boolean matches(String spec, String matcher, BlockState expected, BlockState actual)
    {
        if (matcher.startsWith("#"))
        {
            final Identifier tag = Identifier.tryParse(matcher.substring(1));
            return tag != null && actual.is(TagKey.create(Registries.BLOCK, tag));
        }
        if (matcher.equals("block")) return actual.is(expected.getBlock());
        if (matcher.equals("windmill")) return actual.getBlock() instanceof MechanicalWindmill;
        if (matcher.equals("charcoal_min_7")) return actual.is(expected.getBlock()) && actual.hasProperty(ForgePile.LAYERS)
            && actual.getValue(ForgePile.LAYERS) >= 7;
        if (matcher.equals("source_water")) return actual.getFluidState().isSource()
            && actual.getFluidState().getType() == net.minecraft.world.level.material.Fluids.WATER;
        final int bracket = spec.indexOf('[');
        final String id = bracket < 0 ? spec : spec.substring(0, bracket);
        if (id.startsWith("#"))
        {
            final Identifier tag = Identifier.tryParse(id.substring(1));
            return tag != null && actual.is(TagKey.create(Registries.BLOCK, tag));
        }
        return bracket < 0 ? actual.is(expected.getBlock()) : actual.equals(expected);
    }

    private static BlockState resolve(String spec)
    {
        final int bracket = spec.indexOf('[');
        final String raw = bracket < 0 ? spec : spec.substring(0, bracket);
        final Identifier id = Identifier.tryParse(raw.startsWith("#") ? raw.substring(1) : raw);
        if (id == null) return null;
        final Block block = raw.startsWith("#") ? BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, id))
            .flatMap(group -> group.stream().findFirst()).map(holder -> holder.value()).orElse(null)
            : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        if (block == null) return null;
        BlockState result = block.defaultBlockState();
        if (bracket >= 0 && spec.endsWith("]"))
        {
            final java.util.Map<String, String> properties = new java.util.HashMap<>();
            for (String part : spec.substring(bracket + 1, spec.length() - 1).split(","))
            {
                final String[] pair = part.split("=", 2);
                if (pair.length == 2) properties.put(pair[0].trim(), pair[1].trim());
            }
            result = new BlockItemStateProperties(properties).apply(result);
        }
        return result;
    }

    private static void clear() { selection = null; anchor = null; snapshot = List.of(); }
}
