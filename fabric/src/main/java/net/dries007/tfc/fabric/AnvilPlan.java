/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Chooses one anvil plan by recipe id, after a recipe viewer moves its ingredients in. */
record AnvilPlan(int containerId, Identifier recipe) implements CustomPacketPayload
{
    static final Type<AnvilPlan> TYPE = new Type<>(LFC.id("select_anvil_plan"));
    private static final StreamCodec<ByteBuf, AnvilPlan> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, AnvilPlan::containerId,
        Identifier.STREAM_CODEC, AnvilPlan::recipe, AnvilPlan::new);

    static void register()
    {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE, (packet, context) -> handle(context.player(), packet));
    }

    static void handle(net.minecraft.server.level.ServerPlayer player, AnvilPlan packet)
    {
        if (player.canInteractWithLevel() && player.containerMenu instanceof AnvilMenu menu
            && menu.containerId == packet.containerId && menu.stillValid(player)) menu.choose(player, packet.recipe);
    }

    @Override public Type<AnvilPlan> type() { return TYPE; }
}
