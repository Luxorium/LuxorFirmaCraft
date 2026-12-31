/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** Original no-argument TFC advancement events. */
final class StoneGenericTrigger extends SimpleCriterionTrigger<StoneGenericTrigger.Instance>
{
    private static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
        LootItemCondition.CODEC.optionalFieldOf("player").forGetter(Instance::player)
    ).apply(i, Instance::new));
    private static final Map<String, StoneGenericTrigger> TRIGGERS = new HashMap<>();

    static void register()
    {
        for (String name : new String[]{"full_powderkeg", "full_fertilizer", "lava_lamp", "rotten_compost_kill", "present_day",
            "eat_rotten_food", "perfectly_forged", "full_nutrition", "max_windmill", "basin_pour", "table_pour"})
            TRIGGERS.put(name, Registry.register(BuiltInRegistries.TRIGGER_TYPES, LFC.id(name), new StoneGenericTrigger()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 256 != 0 || !server.tickRateManager().runsNormally()) return;
            final CalendarDate date = CalendarSystem.now(server.overworld());
            final int year = (int) Math.max(java.time.Year.MIN_VALUE, Math.min(java.time.Year.MAX_VALUE, date.year()));
            final java.time.LocalDate calendar = java.time.LocalDate.of(year, date.month(), Math.min(28, date.day()));
            if (java.time.LocalDate.now().isBefore(calendar))
                for (ServerPlayer player : server.getPlayerList().getPlayers()) fire(player, "present_day");
        });
    }

    static void fire(ServerPlayer player, String name)
    {
        final StoneGenericTrigger trigger = TRIGGERS.get(name);
        if (trigger != null) trigger.trigger(player, instance -> true);
    }
    @Override public Codec<Instance> codec() { return CODEC; }
    record Instance(Optional<Holder<LootItemCondition>> player) implements SimpleInstance {}
}
