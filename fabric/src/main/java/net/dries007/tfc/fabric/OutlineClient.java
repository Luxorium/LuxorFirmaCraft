/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Target feedback from TFC's block highlight handler. */
final class OutlineClient
{
    private static final TagKey<Item> CHISEL = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/chisel"));
    private static final TagKey<Item> HAMMER = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    private static final int RED = 0x66ff0000, BLUE = 0x660000ff, GRILL_RED = 0xffff0000;

    static void register()
    {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> {
            final Minecraft mc = Minecraft.getInstance();
            if (outline == null || context.levelState().cameraRenderState == null || context.levelState().cameraRenderState.pos == null
                || mc.level == null || mc.player == null || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != HitResult.Type.BLOCK || !outline.pos().equals(hit.getBlockPos())) return true;
            final Level level = mc.level;
            final BlockPos pos = hit.getBlockPos();
            final BlockState state = level.getBlockState(pos);
            boolean cancel = false;
            final BlockState chiseled = chiseled(level, mc.player, state, hit);
            if (chiseled != null)
            {
                draw(context, pos, chiseled.getShape(level, pos), RED);
                cancel = true;
            }
            if (state.getBlock() instanceof PotteryQuern)
            {
                final VoxelShape shape = PotteryQuern.selectionShape(level, pos, mc.player, hit);
                if (shape != null) { draw(context, pos, shape, RED); cancel = true; }
            }
            else if (state.getBlock() instanceof FirepitGrill)
            {
                final VoxelShape shape = FirepitGrill.selectionShape(hit, pos);
                if (shape != null) { draw(context, pos, shape, GRILL_RED); cancel = true; }
            }
            else if (state.getBlock() instanceof WoodSluice && level.getBlockEntity(pos) instanceof WoodSluiceData)
            {
                final BlockPos waterPos = waterOutput(state, pos);
                if (!level.getBlockState(waterPos).canBeReplaced()) draw(context, waterPos, Shapes.block(), BLUE);
                final BlockPos above = pos.above();
                final var fluid = level.getFluidState(above);
                if (!fluid.isEmpty()) draw(context, above, fluid.getShape(level, above), RED);
            }
            return !cancel;
        });
    }

    static BlockPos waterOutput(BlockState state, BlockPos pos)
    {
        BlockPos output = WoodSluiceData.output(state, pos);
        return state.getValue(WoodSluice.UPPER) ? output : output.relative(state.getValue(WoodSluice.FACING).getOpposite());
    }

    static BlockState chiseled(Level level, Player player, BlockState state, BlockHitResult hit)
    {
        if (!player.getMainHandItem().is(CHISEL) || !player.getOffhandItem().is(HAMMER)) return null;
        final ChiselMode mode = OreChisel.mode(player);
        final StoneRecipe.Input input = new StoneRecipe.Input(state, mode.id());
        final StoneRecipe recipe = level.recipeAccess().getSynchronizedRecipes()
            .getFirstMatch(StoneRecipe.Kind.CHISEL.type, input, level).map(holder -> holder.value()).orElse(null);
        return recipe == null || recipe.result().isEmpty() ? null
            : mode.modify(state, recipe.result().get(), new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static void draw(net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext context, BlockPos pos, VoxelShape shape, int color)
    {
        final var camera = context.levelState().cameraRenderState.pos;
        final var pose = context.poseStack();
        pose.pushPose();
        pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        context.submitNodeCollector().submitShapeOutline(pose, shape, RenderTypes.linesTranslucent(), color, 1f, false);
        pose.popPose();
    }

    private OutlineClient() {}
}
