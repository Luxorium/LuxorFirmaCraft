/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.function.Supplier;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

/** A registered food-preservation trait. Addons register their own instances during initialization. */
public final class FoodTrait
{
    public static final Codec<Holder<FoodTrait>> CODEC = FoodTraits.REGISTRY.holderByNameCodec();
    public static final StreamCodec<RegistryFriendlyByteBuf, Holder<FoodTrait>> STREAM_CODEC = ByteBufCodecs.holderRegistry(FoodTraits.KEY);
    private final Supplier<Double> modifier;
    private final @Nullable String translationKey;
    private final int builtinIndex;

    public FoodTrait(Supplier<Double> modifier, @Nullable String translationKey)
    {
        this.modifier = java.util.Objects.requireNonNull(modifier);
        this.translationKey = translationKey;
        this.builtinIndex = -1;
    }
    FoodTrait(int builtinIndex, String translationKey)
    {
        this.modifier = null;
        this.translationKey = translationKey;
        this.builtinIndex = builtinIndex;
    }
    /** Reads the configured server value, or the server-synchronized value on the client. */
    public float getDecayModifier()
    {
        var clock = IngredientClock.now();
        return FoodTraits.modifier(this, clock == null ? FoodDecayConfig.current() : clock.decaySettings());
    }
    public float getDecayModifier(net.minecraft.world.entity.player.Player player)
    { return FoodTraits.modifier(this, FoodDecayConfig.forPlayer(player)); }
    public @Nullable String translationKey() { return translationKey; }
    int builtinIndex() { return builtinIndex; }
    float supplied()
    {
        try {
            double value = modifier.get();
            return Double.isFinite(value) && value >= 0 && value <= Float.MAX_VALUE ? (float) value : Float.NaN;
        }
        catch (RuntimeException error) { return Float.NaN; }
    }
}
