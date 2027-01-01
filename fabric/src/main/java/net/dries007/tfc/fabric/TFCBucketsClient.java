/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.core.Registry;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

final class TFCBucketsClient
{
    private record Filled() implements ConditionalItemModelProperty
    {
        static final MapCodec<Filled> CODEC = MapCodec.unit(new Filled());
        @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context)
        { return filled(stack); }
        @Override public MapCodec<Filled> type() { return CODEC; }
    }
    private record FluidColor() implements ItemTintSource
    {
        static final MapCodec<FluidColor> CODEC = MapCodec.unit(new FluidColor());
        @Override public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity)
        { return color(stack, level); }
        @Override public MapCodec<FluidColor> type() { return CODEC; }
    }
    static int color(ItemStack stack, ClientLevel level)
    {
        final Casting.Charge charge = stack.get(Casting.METAL);
        if (charge != null && charge.amount() > 0) return PotteryMetalClient.color(level == null ? "unknown" : charge.metal(level));
        final var fluid = PotteryJug.content(stack).variant();
        return fluid.isBlank() ? -1 : 0xff000000 | net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering.getColor(fluid);
    }

    static boolean filled(ItemStack stack)
    {
        final Casting.Charge charge = stack.get(Casting.METAL);
        return charge != null && charge.amount() > 0 || !PotteryJug.content(stack).variant().isBlank();
    }

    static void register()
    {
        Registry.register(BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE, LFC.id("bucket_filled"), Filled.CODEC);
        Registry.register(BuiltInClientRegistries.ITEM_TINT_SOURCE_TYPE, LFC.id("bucket_fluid"), FluidColor.CODEC);
        Registry.register(BuiltInClientRegistries.ITEM_MODEL_TYPE, LFC.id("fluid_container"), FluidContainerModel.Unbaked.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(TFCBucketConfig.Sync.TYPE, (packet, context) -> TFCBucketConfig.accept(packet.settings()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { if (!handler.getConnection().isMemoryConnection()) TFCBucketConfig.reset(); });
    }
    private TFCBucketsClient() {}
}
