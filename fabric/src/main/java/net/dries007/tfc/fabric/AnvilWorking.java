/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** The original persistent per-item anvil work history and selected plan. */
record AnvilWorking(Steps steps, int work, int target, Optional<Identifier> recipe)
{
    record Steps(List<AnvilStep> steps, int total)
    {
        static final Steps EMPTY = new Steps(List.of(), 0);
        static final Codec<Steps> CODEC = RecordCodecBuilder.create(i -> i.group(
            AnvilStep.CODEC.listOf(0, 3).optionalFieldOf("steps", List.of()).forGetter(Steps::steps),
            Codec.INT.optionalFieldOf("total", 0).forGetter(Steps::total)
        ).apply(i, Steps::new));
        static final StreamCodec<ByteBuf, Steps> STREAM = StreamCodec.composite(
            AnvilStep.STREAM_CODEC.apply(ByteBufCodecs.list(3)), Steps::steps,
            ByteBufCodecs.VAR_INT, Steps::total, Steps::new);
        Steps add(AnvilStep step)
        {
            List<AnvilStep> updated = new ArrayList<>(steps);
            if (updated.size() == 3) updated.remove(0);
            updated.add(step);
            return new Steps(List.copyOf(updated), total + 1);
        }
    }

    static final AnvilWorking EMPTY = new AnvilWorking(Steps.EMPTY, 0, 0, Optional.empty());
    static final Codec<AnvilWorking> CODEC = RecordCodecBuilder.create(i -> i.group(
        Steps.CODEC.optionalFieldOf("steps", Steps.EMPTY).forGetter(AnvilWorking::steps),
        Codec.INT.optionalFieldOf("work", 0).forGetter(AnvilWorking::work),
        Codec.INT.optionalFieldOf("target", 0).forGetter(AnvilWorking::target),
        Identifier.CODEC.optionalFieldOf("recipe").forGetter(AnvilWorking::recipe)
    ).apply(i, AnvilWorking::new));
    static final StreamCodec<ByteBuf, AnvilWorking> STREAM = StreamCodec.composite(
        Steps.STREAM, AnvilWorking::steps, ByteBufCodecs.VAR_INT, AnvilWorking::work,
        ByteBufCodecs.VAR_INT, AnvilWorking::target, ByteBufCodecs.optional(Identifier.STREAM_CODEC), AnvilWorking::recipe,
        AnvilWorking::new);
    static final DataComponentType<AnvilWorking> TYPE = DataComponentType.<AnvilWorking>builder().persistent(CODEC).networkSynchronized(STREAM).build();

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath("tfc", "forging"), TYPE);
    }

    static AnvilWorking get(ItemStack stack) { return stack.getOrDefault(TYPE, EMPTY); }
    AnvilWorking choose(Identifier id, int newTarget) { return new AnvilWorking(steps, work, newTarget, Optional.of(id)); }
    AnvilWorking add(AnvilStep step, int movement) { return new AnvilWorking(steps.add(step), work + movement, target, recipe); }
    boolean matches(List<AnvilRule> rules)
    {
        List<AnvilStep> last = steps.steps();
        int n = last.size();
        for (AnvilRule rule : rules)
            if (!rule.matches(n > 0 ? last.get(n - 1) : null, n > 1 ? last.get(n - 2) : null, n > 2 ? last.get(n - 3) : null)) return false;
        return true;
    }
    static void clearIfUnworked(ItemStack stack)
    {
        AnvilWorking work = stack.get(TYPE);
        if (work != null && work.steps.total() == 0) stack.remove(TYPE);
    }
}
