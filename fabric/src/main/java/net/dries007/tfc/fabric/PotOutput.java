/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Registered, persistent result of a cooking-pot recipe. */
public interface PotOutput
{
    ResourceKey<Registry<Type>> KEY = ResourceKey.createRegistryKey(LFC.id("pot_output"));
    Identifier DEFAULT = LFC.id("empty");
    DefaultedRegistry<Type> REGISTRY = FabricRegistryBuilder.createDefaulted(KEY, DEFAULT).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    PotOutput EMPTY = new PotOutput() {};
    Type EMPTY_TYPE = Registry.register(REGISTRY, DEFAULT, input -> Optional.of(EMPTY));
    Type SOUP = Registry.register(REGISTRY, LFC.id("soup"), PotOutputs.Soup::read);
    Type JAM = Registry.register(REGISTRY, LFC.id("jam"), PotOutputs.Jam::read);

    @FunctionalInterface interface Type { Optional<PotOutput> read(ValueInput input); }
    interface Access
    {
        void setResultItem(int index, ItemStack stack);
        void setResultFluid(FluidVariant fluid, long amount, boolean retainRemainder, long consumed);
    }
    static void bootstrap() { }
    static Optional<PotOutput> read(ValueInput input)
    {
        Identifier id = Identifier.tryParse(input.getStringOr("type", ""));
        if (id == null || !REGISTRY.containsKey(id)) return Optional.empty();
        try { return REGISTRY.getValue(id).read(input); }
        catch (RuntimeException e) { return Optional.empty(); }
    }
    static void write(ValueOutput output, PotOutput value)
    {
        Identifier id = REGISTRY.getResourceKey(value.type()).map(ResourceKey::identifier)
            .orElseThrow(() -> new IllegalStateException("Unregistered pot output type"));
        output.putString("type", id.toString()); value.write(output);
    }
    default Type type() { return EMPTY_TYPE; }
    default boolean isEmpty() { return true; }
    default void onFinish(Access access) { }
    /** Return one serving, or an empty stack if the vessel is not accepted. */
    default ItemStack take(ItemStack vessel) { return ItemStack.EMPTY; }
    default void write(ValueOutput output) { }
    default int fluidColor() { return -1; }
    default Identifier texture() { return null; }
    default float fluidYLevel() { return .625f; }
    default ItemStack displayItem() { return ItemStack.EMPTY; }
}
