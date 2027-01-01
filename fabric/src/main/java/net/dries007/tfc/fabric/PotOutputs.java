/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Simple immediate outputs and the two upstream persistent output types. */
final class PotOutputs
{
    private static final TagKey<Item> BOWLS = TagKey.create(Registries.ITEM, LFC.id("soup_bowls"));
    private static final TagKey<Item> SEALED_JARS = TagKey.create(Registries.ITEM, LFC.id("foods/empty_jars_with_lid"));
    static final class Simple implements PotOutput
    {
        private final List<ItemStack> items;
        private final FluidVariant fluid;
        private final long amount, consumed;
        private final boolean retainRemainder;
        Simple(List<ItemStack> items, FluidVariant fluid, long amount, boolean retainRemainder, long consumed)
        { this.items = List.copyOf(items); this.fluid = fluid; this.amount = amount; this.retainRemainder = retainRemainder; this.consumed = consumed; }
        @Override public void onFinish(Access access)
        {
            for (int i = 0; i < items.size(); i++) access.setResultItem(i, items.get(i));
            access.setResultFluid(fluid, amount, retainRemainder, consumed);
        }
    }
    static final class Soup implements PotOutput
    {
        private final ItemStack stack;
        Soup(ItemStack stack) { this.stack = stack; }
        static Optional<PotOutput> read(ValueInput input)
        { return input.read("item", ItemStack.CODEC).filter(item -> !item.isEmpty()).map(Soup::new); }
        @Override public Type type() { return SOUP; }
        @Override public boolean isEmpty() { return stack.isEmpty(); }
        @Override public void onFinish(Access access) { access.setResultFluid(FluidVariant.blank(), 0, false, 0); }
        @Override public ItemStack take(ItemStack vessel)
        {
            if (stack.isEmpty() || !vessel.is(BOWLS)) return ItemStack.EMPTY;
            ItemStack result = stack.split(1); result.set(RecipeBowl.TYPE, new RecipeBowl(vessel.copyWithCount(1))); return result;
        }
        @Override public void write(ValueOutput output) { output.store("item", ItemStack.CODEC, stack); }
        @Override public int fluidColor() { return 0xffa64214; }
        @Override public ItemStack displayItem() { return stack; }
    }
    static final class Jam implements PotOutput
    {
        private final ItemStack unsealed, sealed;
        private final Identifier texture;
        Jam(ItemStack unsealed, ItemStack sealed, Identifier texture)
        { this.unsealed = unsealed; this.sealed = sealed; this.texture = texture; }
        static Optional<PotOutput> read(ValueInput input)
        {
            var unsealed = input.read("unsealed_result", ItemStack.CODEC);
            var sealed = input.read("sealed_result", ItemStack.CODEC);
            var texture = Identifier.tryParse(input.getStringOr("texture", ""));
            return unsealed.isPresent() && sealed.isPresent() && !unsealed.get().isEmpty() && !sealed.get().isEmpty()
                && unsealed.get().getCount() == sealed.get().getCount() && texture != null
                ? Optional.of(new Jam(unsealed.get(), sealed.get(), texture)) : Optional.empty();
        }
        @Override public Type type() { return JAM; }
        @Override public boolean isEmpty() { return unsealed.isEmpty() || sealed.isEmpty(); }
        @Override public void onFinish(Access access) { access.setResultFluid(FluidVariant.blank(), 0, false, 0); }
        @Override public ItemStack take(ItemStack vessel)
        {
            if (isEmpty()) return ItemStack.EMPTY;
            if (vessel.is(LFC.item("empty_jar"))) { sealed.shrink(1); return unsealed.split(1); }
            if (vessel.is(SEALED_JARS)) { unsealed.shrink(1); return sealed.split(1); }
            return ItemStack.EMPTY;
        }
        @Override public void write(ValueOutput output)
        { output.store("unsealed_result", ItemStack.CODEC, unsealed); output.store("sealed_result", ItemStack.CODEC, sealed); output.putString("texture", texture.toString()); }
        @Override public Identifier texture() { return texture; }
        @Override public float fluidYLevel() { return (7f + 3f * Math.clamp(unsealed.getCount(), 0, 4) / 4f) / 16f; }
        @Override public ItemStack displayItem() { return sealed; }
    }
    private PotOutputs() { }
}
