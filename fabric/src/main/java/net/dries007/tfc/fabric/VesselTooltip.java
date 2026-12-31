/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Carries raw components to the client without decoding away unsupported saved items. */
record VesselTooltip(ItemStack stack, int columns, int rows, boolean small) implements TooltipComponent
{
    static Optional<TooltipComponent> forSmall(ItemStack stack)
    {
        if(stack.has(Casting.METAL))return Optional.empty();
        final ItemContainerContents contents=stack.get(DataComponents.CONTAINER);
        if(contents!=null && contents.nonEmptyItemCopyStream().findAny().isPresent())return Optional.of(new VesselTooltip(stack.copy(),2,2,true));
        final CompoundTag raw=stack.get(PotteryLegacyComponents.VESSEL);
        if(raw!=null && raw.getListOrEmpty("items").stream().anyMatch(tag -> !(tag instanceof CompoundTag item) || !item.isEmpty()))
            return Optional.of(new VesselTooltip(stack.copy(),2,2,true));
        return Optional.empty();
    }
    static Optional<TooltipComponent> forKeg(ItemStack stack)
    { return stack.has(PotteryLegacyComponents.CONTENTS) || stack.has(DataComponents.CONTAINER) ? Optional.of(new VesselTooltip(stack.copy(),4,3,false)) : Optional.empty(); }
    static Optional<TooltipComponent> forCrucible(ItemStack stack)
    { return stack.has(CrucibleData.CONTENTS) ? Optional.of(new VesselTooltip(stack.copy(),3,3,false)) : Optional.empty(); }
    /** A block item which pictures its contents. */
    static net.minecraft.world.item.BlockItem item(net.minecraft.world.level.block.Block block,net.minecraft.world.item.Item.Properties properties,java.util.function.Function<ItemStack,Optional<TooltipComponent>> image)
    { return new net.minecraft.world.item.BlockItem(block,properties){@Override public Optional<TooltipComponent> getTooltipImage(ItemStack stack){return image.apply(stack);}}; }
    static Optional<TooltipComponent> forLarge(ItemStack stack)
    {
        final ItemContainerContents contents=stack.get(DataComponents.CONTAINER);
        if(contents!=null && contents.nonEmptyItemCopyStream().findAny().isPresent())return Optional.of(new VesselTooltip(stack.copy(),3,3,false));
        final var raw=stack.get(PotteryLegacyComponents.CONTENTS);
        if(raw instanceof ListTag list && list.isEmpty())return Optional.empty();
        return raw!=null?Optional.of(new VesselTooltip(stack.copy(),3,3,false)):Optional.empty();
    }
}
