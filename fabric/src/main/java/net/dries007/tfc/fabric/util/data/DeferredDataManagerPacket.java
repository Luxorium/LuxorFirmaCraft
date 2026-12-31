/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.util.data;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.IdMapProvider;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.dries007.tfc.fabric.LFC;
import net.dries007.tfc.fabric.network.DataManagerSyncPacket;

/** Keeps tag-backed ingredient decoding on the client packet-processing thread. */
public final class DeferredDataManagerPacket implements CustomPacketPayload
{
    public static final Type<DeferredDataManagerPacket> TYPE = new Type<>(LFC.id("data_managers_deferred"));
    private static final int MAX_BYTES = 1_048_576;
    public static final StreamCodec<RegistryFriendlyByteBuf, DeferredDataManagerPacket> CODEC = new StreamCodec<>()
    {
        @Override
        public DeferredDataManagerPacket decode(RegistryFriendlyByteBuf buffer)
        {
            return new DeferredDataManagerPacket(ByteBufCodecs.byteArray(MAX_BYTES).decode(buffer), buffer.registries(), buffer.ids());
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buffer, DeferredDataManagerPacket packet)
        {
            final var bytes = Unpooled.buffer();
            try
            {
                final var wrapped = new RegistryFriendlyByteBuf(bytes, buffer.registries(), buffer.ids());
                DataManagerSyncPacket.CODEC.encode(wrapped, packet.values);
                final byte[] contents = new byte[bytes.readableBytes()];
                bytes.readBytes(contents);
                ByteBufCodecs.byteArray(MAX_BYTES).encode(buffer, contents);
            }
            finally
            {
                bytes.release();
            }
        }
    };

    private final DataManagerSyncPacket values;
    private final byte[] encoded;
    private final HolderGetter.Provider registries;
    private final IdMapProvider ids;

    public DeferredDataManagerPacket()
    {
        values = new DataManagerSyncPacket();
        encoded = null;
        registries = null;
        ids = null;
    }

    private DeferredDataManagerPacket(byte[] encoded, HolderGetter.Provider registries, IdMapProvider ids)
    {
        this.encoded = encoded;
        this.registries = registries;
        this.ids = ids;
        values = null;
    }

    public void handle(RegistryAccess unused)
    {
        // Keep the exact registry lookup and ID map used by the network decoder.
        final var bytes = Unpooled.wrappedBuffer(encoded);
        try
        {
            final var packet = DataManagerSyncPacket.CODEC.decode(new RegistryFriendlyByteBuf(bytes, registries, ids));
            if (bytes.isReadable()) throw new IllegalArgumentException("Trailing data manager sync bytes");
            packet.handle(false);
        }
        finally
        {
            bytes.release();
        }
    }

    @Override
    public Type<DeferredDataManagerPacket> type()
    {
        return TYPE;
    }
}
