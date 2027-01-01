/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Device providers adapted from TFC's BlockEntityTooltips. */
final class DeviceInspection
{
    static void register(InspectionTips.Blocks callbacks)
    {
        callbacks.register("barrel", (level, state, pos, entity, player, tip) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof BarrelData barrel)) return;
            var data = barrel.inspection(server);
            if (data == null || data.remaining() <= 0) return;
            var id = data.recipe().id();
            if (id == null) return;
            tip.accept(Component.translatable("tfc.recipe.barrel." + id.getNamespace() + "." + id.getPath().replace('/', '.')));
            long offset = data.sealed() - CalendarSystem.playerTicks(server);
            long calendar = CalendarSystem.now(server).ticks() + scaled(server, offset);
            tip.accept(Component.translatable("tfc.jade.sealed_date", date(new CalendarDate(calendar, CalendarSystem.now(server).daysInMonth()))));
            timeLeft(server, tip, data.remaining());
        }, Barrel.class);
        callbacks.register("bellows", (level, state, pos, entity, player, tip) -> {
            if (entity instanceof Bellows.Data data)
            {
                int step = Math.clamp((int) ((data.extension(0f) - .125f) * 20f), 0, 10);
                if (step > 0) tip.accept(Component.translatable("tfc.jade.bellows_" + step));
            }
        }, Bellows.class);
        callbacks.register("blast_furnace", (level, state, pos, entity, player, tip) -> {
            if (level instanceof ServerLevel && entity instanceof BlastFurnaceData data && data.ready())
            {
                heat(tip, data.temperature);
                tip.accept(Component.translatable("tfc.jade.input_stacks", data.inputs.size()));
                tip.accept(Component.translatable("tfc.jade.catalyst_stacks", data.catalysts.size()));
                tip.accept(Component.translatable("tfc.jade.fuel_stacks", data.fuels.size()));
            }
        }, BlastFurnace.class);
        callbacks.register("bloomery", (level, state, pos, entity, player, tip) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof ForgeBloomeryData data)) return;
            if (data.inspectionCount() < 0) return;
            tip.accept(Component.translatable("tfc.jade.input_stacks", data.inspectionCount()));
            if (state.getValue(BlockStateProperties.LIT))
            {
                var recipe = data.inspectionRecipe(server);
                if (recipe != null && data.inspectionRemaining(server, recipe) > 0)
                {
                    timeLeft(server, tip, data.inspectionRemaining(server, recipe));
                    tip.accept(Component.translatable("tfc.jade.creating", recipe.result().create().getHoverName()));
                }
            }
        }, ForgeBloomery.class);
        callbacks.register("bloom", (level, state, pos, entity, player, tip) -> {
            if (entity instanceof ForgeBloom.Data data && data.unknown == null && !data.item.isEmpty() && data.count > 0)
            { item(tip, data.item, data.count); stackHeat(level, player, tip, data.item); }
        }, ForgeBloom.class);
        callbacks.register("charcoal_forge", (level, state, pos, entity, player, tip) -> {
            if (level instanceof ServerLevel && entity instanceof ForgeData data) heat(tip, data.inspectionTemperature());
        }, Forge.class);
        callbacks.register("crucible", (level, state, pos, entity, player, tip) -> {
            if (level instanceof ServerLevel && entity instanceof CrucibleData data) heat(tip, data.temperature());
        }, Crucible.class);
        callbacks.register("firebox", (level, state, pos, entity, player, tip) -> {
            if (level instanceof ServerLevel && entity instanceof FireboxData data) heat(tip, data.temperature);
        }, Firebox.class);
        callbacks.register("firepit", (level, state, pos, entity, player, tip) -> {
            if (!(level instanceof ServerLevel) || !(entity instanceof FirepitData pit)) return;
            heat(tip, pit.grillTemperature());
            if (state.hasProperty(Firepit.SMOKE_LEVEL)) tip.accept(Component.translatable("tfc.jade.smoke_level", state.getValue(Firepit.SMOKE_LEVEL)));
            if (pit.ash() > 0) item(tip, new ItemStack(LFC.item("powder/wood_ash")), pit.ash());
            if (pit instanceof FirepitPotData pot)
            {
                if (pot.isBoiling()) tip.accept(Component.translatable("tfc.tooltip.pot_boiling"));
                else
                {
                    ItemStack output = pot.inspectionOutput();
                    if (!output.isEmpty())
                    {
                        tip.accept(Component.translatable("tfc.tooltip.pot_finished"));
                        item(tip, output, output.getCount());
                    }
                }
            }
        }, Firepit.class);
        callbacks.register("pit_kiln_internal", (level, state, pos, entity, player, tip) -> kiln(level, pos, tip), PotteryKiln.class);
        callbacks.register("pit_kiln_above", (level, state, pos, entity, player, tip) -> kiln(level, pos.below(), tip), FireBlock.class);
        callbacks.register("powder_keg", (level, state, pos, entity, player, tip) -> {
            if (entity instanceof PowderKegData data && data.ready()) tip.accept(Component.translatable("tfc.jade.explosion_strength", data.strength()));
        }, PowderKeg.class);
        callbacks.register("loom", DeviceInspection::loom, Loom.class);
        callbacks.register("power_loom", DeviceInspection::loom, PowerLoom.class);
        callbacks.register("ingot_pile", (level, state, pos, entity, player, tip) -> {
            if (!(entity instanceof IngotPiles.Data data) || !data.ready()) return;
            List<ItemStack> distinct = new ArrayList<>(); List<Integer> counts = new ArrayList<>();
            for (ItemStack stack : data.entries)
            {
                int index = -1;
                for (int i = 0; i < distinct.size(); i++) if (ItemStack.isSameItem(distinct.get(i), stack)) { index = i; break; }
                if (index < 0) { distinct.add(stack); counts.add(1); } else counts.set(index, counts.get(index) + 1);
            }
            for (int i = 0; i < distinct.size(); i++) item(tip, distinct.get(i), counts.get(i));
        }, IngotPiles.Pile.class);
        callbacks.register("hot_poured_glass", (level, state, pos, entity, player, tip) -> {
            if (entity instanceof GlassPour.Data data && !data.basin && state.hasProperty(GlassPour.Hot.FLAT) && !state.getValue(GlassPour.Hot.FLAT))
            {
                tip.accept(Component.translatable("tfc.tooltip.glass.flatten_me"));
                if (level instanceof ServerLevel server && data.created >= 0) timeLeft(server, tip, 4000 - (CalendarSystem.now(server).ticks() - data.created), false);
            }
        }, GlassPour.Hot.class);
        callbacks.register("mold_table", (level, state, pos, entity, player, tip) -> {
            if (entity instanceof MoldTable.Data data && data.unresolved.isEmpty()) stackHeat(level, player, tip, data.items.get(0));
        }, MoldTable.class);
        callbacks.register("placed_item", (level, state, pos, entity, player, tip) -> {
            if (!(entity instanceof PotteryPlacedItem.Data data) || data.unresolved != null) return;
            for (ItemStack stack : data.items) if (!stack.isEmpty()) { tip.accept(stack.getHoverName()); stackHeat(level, player, tip, stack); }
        }, PotteryPlacedItem.class);
        callbacks.register("scraping", (level, state, pos, entity, player, tip) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof ScrapingBlock.Data data) || data.unresolved != null || data.positions == (short) -1) return;
            var stack = data.items.get(0); var recipe = ScrapingRecipe.find(stack, server);
            if (recipe != null)
            {
                ItemStack result = recipe.result().stack().map(template -> template.create()).orElse(ItemStack.EMPTY);
                if (!result.isEmpty()) tip.accept(Component.empty().append(stack.getHoverName()).append(" > ").append(result.getHoverName()));
            }
        }, ScrapingBlock.class);
    }

    private static void loom(Level level, net.minecraft.world.level.block.state.BlockState state, BlockPos pos,
        net.minecraft.world.level.block.entity.BlockEntity entity, Player player, Consumer<Component> tip)
    {
        if (!(level instanceof ServerLevel server) || !(entity instanceof LoomData loom) || loom.unresolved()) return;
        if (loom instanceof PowerLoom.Data powered)
        {
            var rotation = powered.mechanicalNode().rotation();
            if (rotation != null && rotation.speed() != 0)
                tip.accept(Component.translatable("tfc.tooltip.rotation.angular_velocity.revolutions_per_minute",
                    "%.1f".formatted(Math.abs(rotation.positiveSpeed()) / (Math.PI * 2) * 1200)));
        }
        var recipe = LoomRecipes.find(loom.inspectionInput(), server);
        if (recipe == null) return;
        ItemStack output = recipe.result().stack().map(template -> template.create()).orElse(ItemStack.EMPTY);
        if (!output.isEmpty()) tip.accept(Component.translatable("tfc.jade.loom_progress", loom.visualProgress(), recipe.steps(), output.getHoverName()));
    }

    private static void kiln(Level level, BlockPos pos, Consumer<Component> tip)
    {
        if (!(level instanceof ServerLevel server) || !level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof PotteryKiln.KilnData data) || !data.inspectionReady()) return;
        if (data.inspectionLit()) timeLeft(server, tip, data.inspectionRemaining(server));
        else
        {
            tip.accept(Component.translatable("tfc.jade.straws", data.inspectionStraw()));
            tip.accept(Component.translatable("tfc.jade.logs", data.inspectionLogs()));
        }
    }

    private static void item(Consumer<Component> tip, ItemStack stack, int count)
    {
        tip.accept(Component.literal(count + "x ").append(stack.getHoverName()));
    }

    /** Read an item's current temperature with the same clocks used by its heat component. */
    private static void stackHeat(Level level, Player player, Consumer<Component> tip, ItemStack stack)
    {
        if (stack.isEmpty()) return;
        var charge = stack.get(Casting.METAL);
        if (charge != null) { heat(tip, charge.temperature(level, level.getGameTime(), Casting.isVessel(stack))); return; }
        var component = stack.get(HeatComponent.TYPE);
        if (component == null) return;
        if (level instanceof ServerLevel server) heat(tip, component.temperature(stack, CalendarSystem.playerTicks(server)));
        else CalendarSystem.snapshot(player).ifPresent(snapshot -> heat(tip, component.temperature(stack, snapshot.playerTicks())));
    }

    /** The upstream default heat display, independent of client classes. */
    static void heat(Consumer<Component> tip, float temperature)
    {
        if (!(temperature > 0)) return;
        float[] bounds = {0, 80, 210, 480, 580, 730, 930, 1100, 1300, 1400, 1500, 1600};
        String[] names = {"warming", "hot", "very_hot", "faint_red", "dark_red", "bright_red", "orange", "yellow", "yellow_white", "white", "brilliant_white"};
        ChatFormatting[] colors = {ChatFormatting.GRAY, ChatFormatting.GRAY, ChatFormatting.GRAY, ChatFormatting.DARK_RED,
            ChatFormatting.DARK_RED, ChatFormatting.RED, ChatFormatting.GOLD, ChatFormatting.YELLOW, ChatFormatting.YELLOW,
            ChatFormatting.WHITE, ChatFormatting.WHITE};
        int index = 0; while (index < names.length - 1 && temperature >= bounds[index + 1]) index++;
        MutableComponent text = Component.translatable("tfc.enum.heat." + names[index]).withStyle(colors[index]);
        if (index < names.length - 1) for (int i = 1; i <= 4; i++)
            if (temperature > bounds[index] + i * .2f * (bounds[index + 1] - bounds[index])) text.append("\u066D");
        tip.accept(text);
    }

    private static long scaled(ServerLevel level, long ticks)
    {
        var server = level.getServer();
        float rate = server.clockManager().getInstance(server.registryAccess().getOrThrow(WorldClocks.OVERWORLD)).rate();
        return Float.isFinite(rate) && rate > 0 ? CalendarMath.scale(ticks, rate, false) : 0;
    }
    private static Component date(CalendarDate date)
    {
        return Component.translatable("tfc.tooltip.calendar_hour_minute_month_day_year", "%d:%02d".formatted(date.hour(), date.minute()),
            Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(Locale.ROOT)), date.day(), date.year());
    }
    private static void timeLeft(ServerLevel level, Consumer<Component> tip, long ticks) { timeLeft(level, tip, ticks, true); }
    private static void timeLeft(ServerLevel level, Consumer<Component> tip, long ticks, boolean playerTicks)
    {
        if (ticks <= 0) return;
        long value = playerTicks ? scaled(level, ticks) : ticks;
        long hours = value / CalendarDate.HOUR, days = value / CalendarDate.DAY;
        int daysInMonth = CalendarSystem.now(level).daysInMonth();
        Component duration;
        if (days == 0) duration = Component.translatable("tfc.tooltip.time_delta_hours_minutes", hours == 0 ? "00" : Long.toString(hours), "%02d".formatted(60 * (value % CalendarDate.HOUR) / CalendarDate.HOUR));
        else if (days < daysInMonth) duration = Component.translatable("tfc.tooltip.time_delta_days", days);
        else if (days < 12L * daysInMonth) duration = Component.translatable("tfc.tooltip.time_delta_months_days", days / daysInMonth, days % daysInMonth);
        else duration = Component.translatable("tfc.tooltip.time_delta_years_months_days", days / (12L * daysInMonth), days / daysInMonth % 12, days % daysInMonth);
        tip.accept(Component.translatable("tfc.jade.time_left", duration));
    }

    private DeviceInspection() {}
}
