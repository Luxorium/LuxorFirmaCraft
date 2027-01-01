/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.ServerConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Persistent forging quality, using the upstream component format and server-defined bonuses. */
public record ForgingBonus(Grade type, Optional<String> author)
{
    public enum Grade implements StringRepresentable
    {
        NONE, MODEST, WELL, EXPERT, PERFECT;

        static final Codec<Grade> CODEC = StringRepresentable.fromValues(Grade::values);
        private static final Grade[] VALUES = values();
        static final StreamCodec<ByteBuf, Grade> STREAM = ByteBufCodecs.BYTE.map(index -> VALUES[index], grade -> (byte) grade.ordinal());

        @Override
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        public float efficiency() { return efficiency(TFCConfig.SERVER); }
        float efficiency(ServerConfig config) { return 1f + (config.anvilMaxEfficiencyMultiplier.get().floatValue() - 1f) * (ordinal() * 0.25f); }
        public float durability() { return TFCConfig.SERVER.anvilMaxDurabilityMultiplier.get().floatValue() * (ordinal() * 0.25f); }
        public float damage() { return 1f + (TFCConfig.SERVER.anvilMaxDamageMultiplier.get().floatValue() - 1f) * (ordinal() * 0.25f); }

        /** Upstream anvil thresholds, ordered from best to worst. */
        public static Grade byRatio(float ratio)
        {
            if (ratio < TFCConfig.SERVER.anvilPerfectlyForgedThreshold.get()) return PERFECT;
            if (ratio < TFCConfig.SERVER.anvilExpertForgedThreshold.get()) return EXPERT;
            if (ratio < TFCConfig.SERVER.anvilWellForgedThreshold.get()) return WELL;
            if (ratio < TFCConfig.SERVER.anvilModestlyForgedThreshold.get()) return MODEST;
            return NONE;
        }
    }

    private static final Codec<ForgingBonus> CODEC = RecordCodecBuilder.create(i -> i.group(
        Grade.CODEC.fieldOf("type").forGetter(ForgingBonus::type),
        Codec.sizeLimitedString(32).optionalFieldOf("author").forGetter(ForgingBonus::author)
    ).apply(i, ForgingBonus::new));
    private static final StreamCodec<ByteBuf, ForgingBonus> STREAM = StreamCodec.composite(
        Grade.STREAM, ForgingBonus::type,
        ByteBufCodecs.optional(ByteBufCodecs.stringUtf8(32)), ForgingBonus::author,
        ForgingBonus::new);
    public static final DataComponentType<ForgingBonus> TYPE = DataComponentType.<ForgingBonus>builder()
        .persistent(CODEC).networkSynchronized(STREAM).build();
    private static final ForgingBonus EMPTY = new ForgingBonus(Grade.NONE, Optional.empty());
    private static final ThreadLocal<ServerLevel> CRAFTING_LEVEL = new ThreadLocal<>();

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath("tfc", "forging_bonus"), TYPE);
    }

    public static Grade get(ItemStack stack) { return stack.getOrDefault(TYPE, EMPTY).type; }

    public static void set(ItemStack stack, Grade grade, Player player)
    {
        if (grade != Grade.NONE)
            stack.set(TYPE, new ForgingBonus(grade, player == null ? Optional.empty() : Optional.of(player.getName().getString())));
    }

    public static ItemStack copy(ItemStack input, ItemStack output)
    {
        ForgingBonus bonus = input.get(TYPE);
        if (bonus != null && !output.isEmpty()) output.set(TYPE, bonus);
        return output;
    }

    /** Copy the best or worst welding input, preserving the chosen smith's name. */
    public static ItemStack copyWeldBonus(ItemStack first, ItemStack second, ItemStack output, boolean best)
    {
        boolean firstIsHigher = get(first).ordinal() > get(second).ordinal();
        return copy(firstIsHigher == best ? first : second, output);
    }

    public static int applyLikeUnbreaking(ItemStack stack, RandomSource random, int originalDamage)
    {
        Grade grade = get(stack);
        int damage = originalDamage;
        if (grade != Grade.NONE)
        {
            // Preserve the upstream loop and its changing bound.
            for (int i = 0; i < damage; i++)
                if (random.nextFloat() < grade.durability()) damage--;
        }
        return damage;
    }

    public static <T> T withCraftingLevel(Level level, Supplier<T> action)
    {
        ServerLevel previous = CRAFTING_LEVEL.get();
        if (level instanceof ServerLevel server) CRAFTING_LEVEL.set(server);
        else CRAFTING_LEVEL.remove();
        try { return action.get(); }
        finally
        {
            if (previous == null) CRAFTING_LEVEL.remove();
            else CRAFTING_LEVEL.set(previous);
        }
    }

    public static ItemStack damageCraftingRemainder(ItemStack input)
    {
        ItemStack tool = input.copyWithCount(1);
        if (tool.isDamageableItem())
        {
            ServerLevel level = CRAFTING_LEVEL.get();
            if (level != null) tool.hurtAndBreak(1, level, null, broken -> {});
            else if (tool.nextDamageWillBreak()) tool.shrink(1);
            else tool.setDamageValue(tool.getDamageValue() + 1);
        }
        return tool.has(DataComponents.MAX_DAMAGE) && tool.has(DataComponents.DAMAGE) ? tool : ItemStack.EMPTY;
    }

    public static float miningSpeed(Player player, float speed)
    {
        return speed * get(player.getMainHandItem()).efficiency(TFCConfig.server(player.level()));
    }

    public static float damage(DamageSource source, float amount)
    {
        if (amount == Float.MAX_VALUE) return amount;
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity living)
            return amount * get(living.getMainHandItem()).damage();
        if (direct instanceof ThrownTrident thrown && thrown.getWeaponItem().getItem() instanceof KnappingTools.Javelin)
            return amount * get(thrown.getWeaponItem()).damage();
        if (direct instanceof ThrownJavelin thrown && thrown.getWeaponItem().getItem() instanceof KnappingTools.Javelin)
            return amount * get(thrown.getWeaponItem()).damage();
        return amount;
    }

    public static Component tooltip(ItemStack stack)
    {
        ForgingBonus bonus = stack.get(TYPE);
        if (bonus == null || bonus.type == Grade.NONE) return null;
        Component grade = Component.translatable("tfc.enum.forgingbonus." + bonus.type.getSerializedName());
        return bonus.author.<Component>map(name -> Component.translatable("tfc.tooltip.author", grade, name)).orElse(grade);
    }
}
