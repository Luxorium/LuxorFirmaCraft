/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

final class FlowerCutting extends Item
{
    record Plant(ItemStack stack)
    {
        static final Codec<Plant> CODEC = ItemStack.CODEC.xmap(Plant::new, Plant::stack);
        static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Plant> STREAM = ItemStack.STREAM_CODEC.map(Plant::new, Plant::stack);
        Plant { stack = stack.copy(); }
        @Override public boolean equals(Object object) { return object instanceof Plant plant && ItemStack.matches(stack, plant.stack); }
        @Override public int hashCode() { return ItemStack.hashItemAndComponents(stack); }
    }
    static final DataComponentType<Plant> PLANT = DataComponentType.<Plant>builder().persistent(Plant.CODEC).networkSynchronized(Plant.STREAM).build();
    private static final TagKey<Item> SHEARS = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/shear"));
    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("plant"), PLANT);
        LFC.item("flower_cutting", FlowerCutting::new);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            var state = level.getBlockState(hit.getBlockPos());
            Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            ItemStack held = player.getItemInHand(hand);
            if (!held.is(SHEARS) || !state.is(BlockTags.FLOWERS) || !id.getNamespace().equals("tfc") || !id.getPath().startsWith("plant/")
                || player.isSpectator() || !player.mayBuild() || !level.mayInteract(player,hit.getBlockPos())) return InteractionResult.PASS;
            ItemStack plant = new ItemStack(state.getBlock());
            if (plant.isEmpty()) return InteractionResult.PASS;
            if (level instanceof ServerLevel server)
            {
                held.hurtAndBreak(1,player,hand);
                server.playSound(null, hit.getBlockPos(), SoundEvents.SHEEP_SHEAR, SoundSource.BLOCKS, 1f, 1f);
                server.removeBlock(hit.getBlockPos(),false);
                ItemStack cutting = new ItemStack(LFC.item("flower_cutting"));
                cutting.set(PLANT,new Plant(plant));
                Block.popResource(server,hit.getBlockPos(),cutting);
            }
            return InteractionResult.SUCCESS;
        });
    }
    FlowerCutting(Properties properties) { super(properties); }
    static ItemStack grow(ItemStack cutting)
    {
        Plant plant = cutting.get(PLANT);
        return plant == null || plant.stack.isEmpty() ? ItemStack.EMPTY : plant.stack.copyWithCount(2);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag)
    {
        Plant plant = stack.get(PLANT);
        if (plant != null && !plant.stack.isEmpty()) tooltip.accept(Component.translatable("tfc.tooltip.flower_cutting",plant.stack.getHoverName()));
    }
}
