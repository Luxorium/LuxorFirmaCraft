/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
record PetCommand(int entity,int command) implements CustomPacketPayload
{
    static final Type<PetCommand> TYPE=new Type<>(LFC.id("pet_command"));
    static final StreamCodec<ByteBuf,PetCommand> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,PetCommand::entity,ByteBufCodecs.VAR_INT,PetCommand::command,PetCommand::new);
    static void register()
    {
        PayloadTypeRegistry.serverboundPlay().register(TYPE,CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE,(packet,context)->handle(context.player(),packet));
    }
    static void handle(net.minecraft.server.level.ServerPlayer player, PetCommand packet)
    {
        if (!player.isAlive() || !player.canInteractWithLevel() || packet.command < 0 || packet.command >= PetAnimal.Command.values().length) return;
        if (player.level().getEntity(packet.entity) instanceof PetAnimal pet && pet.isAlive() && !pet.isRemoved()
            && pet.level() == player.level() && player.distanceToSqr(pet) < 64
            && player.isWithinEntityInteractionRange(pet, 4) && pet.isOwnedBy(player))
            pet.receiveCommand(player, PetAnimal.Command.values()[packet.command]);
    }
    @Override public Type<PetCommand> type(){return TYPE;}
}
