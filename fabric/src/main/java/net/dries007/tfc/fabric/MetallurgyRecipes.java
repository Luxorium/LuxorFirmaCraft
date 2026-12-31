/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

final class MetallurgyRecipes
{
    private static final Set<ServerPlayer> PENDING = new HashSet<>();
    private static List<AlloyRecipe> clientAlloys = List.of();
    private static List<CastingRecipe> clientCasting = List.of();
    private static boolean reloading;

    record Sync(List<AlloyRecipe> alloys, List<CastingRecipe> casting, List<FirepitHeatingRecipe> heating) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE = new Type<>(LFC.id("metallurgy_recipes"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(
            AlloyRecipe.STREAM.apply(ByteBufCodecs.list()), Sync::alloys,
            CastingRecipe.STREAM.apply(ByteBufCodecs.list()), Sync::casting,
            FirepitHeatingRecipe.STREAM.apply(ByteBufCodecs.list()), Sync::heating, Sync::new);
        @Override public Type<Sync> type() { return TYPE; }
    }

    static void register()
    {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> reloading = true);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> reloading = false);
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> PENDING.add(player));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (reloading || PENDING.isEmpty()) return;
            final List<AlloyRecipe> alloys = new ArrayList<>();
            final List<CastingRecipe> casting = new ArrayList<>();
            final List<FirepitHeatingRecipe> heating = new ArrayList<>();
            for (var holder : server.overworld().recipeAccess().getRecipes())
            {
                if (holder.value() instanceof AlloyRecipe alloy) alloys.add(alloy);
                else if (holder.value() instanceof CastingRecipe cast) casting.add(cast);
                else if (holder.value() instanceof FirepitHeatingRecipe heat) heating.add(heat);
            }
            final Sync packet = new Sync(List.copyOf(alloys), List.copyOf(casting), List.copyOf(heating));
            final var pending = Set.copyOf(PENDING);
            PENDING.clear();
            for (ServerPlayer player : pending)
                if (server.getPlayerList().getPlayer(player.getUUID()) == player && ServerPlayNetworking.canSend(player, Sync.TYPE))
                    ServerPlayNetworking.send(player, packet);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { PENDING.clear(); reloading = false; });
    }

    static void accept(Sync sync)
    {
        clientAlloys = List.copyOf(sync.alloys());
        clientCasting = List.copyOf(sync.casting());
    }
    static void clear() { clientAlloys = List.of(); clientCasting = List.of(); }
    static List<AlloyRecipe> alloys() { return clientAlloys; }
    static List<CastingRecipe> casting() { return clientCasting; }
}
