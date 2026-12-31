/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.blocks.BlockPredicateArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.levelgen.Heightmap;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Permission-gated administrative command bridges. */
final class TFCWorldCommands
{
    private static final String[] METALS = {"copper", "bismuth_bronze", "black_bronze", "bronze", "wrought_iron", "steel", "black_steel", "blue_steel", "red_steel"};
    private static final TagKey<Block> PROSPECTABLE = TagKey.create(Registries.BLOCK, LFC.id("prospectable"));

    static void register()
    {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> {
            var trimPattern = argument("pattern", ItemArgument.item()).executes(c -> trim(c, null));
            for (String metal : METALS) trimPattern.then(literal(metal).executes(c -> trim(c, metal)));
            var clearRadius = argument("radius", IntegerArgument.integer(1, 250)).executes(c -> clear(c, "all"));
            for (String preset : new String[]{"all", "raw_rock", "earth", "not_ore"})
                clearRadius.then(literal(preset).executes(c -> clear(c, preset)));
            dispatcher.register(literal("tfc")
                .then(literal("count").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(argument("radius", IntegerArgument.integer(1, 250))
                        .then(argument("block", BlockPredicateArgument.blockPredicate()).executes(TFCWorldCommands::count))))
                .then(literal("propick").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(literal("scan").executes(TFCWorldCommands::scan))
                    .then(literal("clearworld").executes(TFCWorldCommands::clearPropick)))
                .then(literal("clearworld").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).then(clearRadius))
                .then(literal("trim").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(argument("material", ItemArgument.item()).then(trimPattern))));
        });
    }

    private static int count(CommandContext<CommandSourceStack> c) throws CommandSyntaxException
    {
        var source = c.getSource(); ServerLevel level = source.getLevel(); BlockPos center = BlockPos.containing(source.getPosition());
        int radius = IntegerArgument.getInteger(c, "radius"), count = 0; BlockPos example = null;
        Predicate<BlockInWorld> filter = BlockPredicateArgument.getBlockPredicate(c, "block");
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            for (int y = level.getMinY(); y <= level.getMaxY(); y++)
            {
                cursor.set(center.getX() + x, y, center.getZ() + z);
                if (filter.test(new BlockInWorld(level, cursor, true))) { count++; if (example == null) example = cursor.immutable(); }
            }
        final int total = count; final BlockPos location = example;
        source.sendSuccess(() -> {
            var text = Component.translatable("tfc.commands.count_block.done", total);
            if (location != null) text.append(" ").append(ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", location.getX(), location.getY(), location.getZ()))
                .withStyle(style -> style.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.SuggestCommand("/tp @s " + location.getX() + " " + location.getY() + " " + location.getZ()))
                    .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chat.coordinates.tooltip")))));
            return text;
        }, true);
        return 1;
    }

    private static int scan(CommandContext<CommandSourceStack> c)
    {
        var source = c.getSource();
        var results = OreProspecting.scan(source.getLevel(), BlockPos.containing(source.getPosition()));
        if (results.isEmpty()) source.sendSuccess(() -> Component.translatable("tfc.tooltip.propick.nothing"), true);
        else results.object2IntEntrySet().forEach(entry -> source.sendSuccess(() -> Component.translatable("tfc.commands.propick.found_blocks", entry.getIntValue(), entry.getKey().getName()), true));
        return 1;
    }

    private static int clearPropick(CommandContext<CommandSourceStack> c)
    {
        var source = c.getSource(); ServerLevel level = source.getLevel(); BlockPos center = BlockPos.containing(source.getPosition());
        int found = 0, cleared = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-12, -12, -12), center.offset(12, 12, 12)))
        {
            if (level.getBlockState(pos).is(PROSPECTABLE)) found++;
            else { level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); cleared++; }
        }
        final int ores = found, removed = cleared;
        source.sendSuccess(() -> Component.translatable("tfc.commands.propick.cleared", ores, removed), true);
        return 1;
    }

    private static int clear(CommandContext<CommandSourceStack> c, String preset)
    {
        var source = c.getSource(); ServerLevel level = source.getLevel(); BlockPos center = BlockPos.containing(source.getPosition());
        int radius = IntegerArgument.getInteger(c, "radius"), removed = 0;
        Set<Block> ore = new HashSet<>();
        if (preset.equals("not_ore")) level.registryAccess().lookupOrThrow(Registries.FEATURE).listElements().forEach(holder -> {
            if (holder.value() instanceof GeologyVeinFeature vein) ore.addAll(vein.outputBlocks());
        });
        if (preset.equals("not_ore") && ore.isEmpty())
        {
            source.sendFailure(Component.literal("No TFC vein outputs are loaded; cannot determine which blocks to keep."));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("tfc.commands.clear_world.starting"), true);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
        {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, center.getX() + x, center.getZ() + z);
            for (int y = level.getMinY(); y < top; y++)
            {
                cursor.set(center.getX() + x, y, center.getZ() + z);
                BlockState state = level.getBlockState(cursor);
                if (!state.isAir() && clearMatches(state, preset, ore))
                {
                    level.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    removed++;
                }
            }
        }
        final int total = removed;
        source.sendSuccess(() -> Component.translatable("tfc.commands.clear_world.done", total), true);
        return 1;
    }

    private static boolean clearMatches(BlockState state, String preset, Set<Block> ore)
    {
        if (preset.equals("all")) return true;
        if (preset.equals("not_ore")) return !ore.contains(state.getBlock());
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals(LFC.MOD_ID)) return false;
        String path = id.getPath();
        boolean raw = path.startsWith("rock/raw/");
        return raw || preset.equals("earth") && (path.startsWith("rock/hardened/") || path.startsWith("rock/gravel/")
            || path.startsWith("dirt/") || path.startsWith("grass/") || path.startsWith("sand/"));
    }

    private static int trim(CommandContext<CommandSourceStack> c, String metal) throws CommandSyntaxException
    {
        var source = c.getSource(); ServerPlayer player = source.getPlayerOrException();
        ItemStack material = ItemArgument.getItem(c, "material").item().value().getDefaultInstance();
        ItemStack template = ItemArgument.getItem(c, "pattern").item().value().getDefaultInstance();
        if (!material.has(DataComponents.PROVIDES_TRIM_MATERIAL)) { source.sendFailure(Component.translatable("tfc.commands.trim.bad_material")); return 0; }
        ArmorTrim result = null;
        for (var holder : source.getLevel().recipeAccess().getRecipes())
            if (holder.value() instanceof SmithingTrimRecipe recipe && recipe.templateIngredient().isPresent() && recipe.templateIngredient().get().test(template))
            {
                ItemStack sample = recipe.assemble(new SmithingRecipeInput(template, new ItemStack(Items.IRON_CHESTPLATE), material));
                result = sample.get(DataComponents.TRIM);
                if (result != null) break;
            }
        if (result == null) { source.sendFailure(Component.translatable("tfc.commands.trim.bad_template")); return 0; }
        if (metal == null)
        {
            if (player.getMainHandItem().isEmpty()) { source.sendFailure(Component.translatable("tfc.commands.trim.not_armor")); return 0; }
            player.getMainHandItem().set(DataComponents.TRIM, result);
        }
        else for (String slot : new String[]{"helmet", "chestplate", "greaves", "boots"})
        {
            ItemStack stack = new ItemStack(LFC.item("metal/" + slot + "/" + metal));
            stack.set(DataComponents.TRIM, result);
            player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
        }
        return 1;
    }
}
