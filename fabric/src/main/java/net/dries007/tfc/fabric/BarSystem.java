/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;

/** Registry of item bars; the built-in displays are supplied on the client. */
public final class BarSystem
{
    public static final ResourceKey<Registry<Bar>> KEY = ResourceKey.createRegistryKey(LFC.id("bars"));
    public static final Registry<Bar> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();
    private static final ThreadLocal<Boolean> CHECKING = ThreadLocal.withInitial(() -> false);
    private static Access access;
    public static final Bar HEAT = register(LFC.id("heat"), new Builtin(true));
    public static final Bar EGG = register(LFC.id("egg"), new Builtin(false));

    public interface Bar
    {
        int WIDTH = 13;
        int getBarColor(ItemStack stack);
        boolean isBarVisible(ItemStack stack);
        int getBarWidth(ItemStack stack);
        ItemStack createDefaultItem(ItemStack stack);
        default boolean overridesOtherBars() { return false; }
    }
    interface Access
    {
        boolean visible(boolean heat, ItemStack stack);
        int width(boolean heat, ItemStack stack);
        int color(boolean heat, ItemStack stack);
    }
    private record Builtin(boolean heat) implements Bar
    {
        @Override public boolean isBarVisible(ItemStack stack) { return access != null && access.visible(heat, stack); }
        @Override public int getBarWidth(ItemStack stack) { return access == null ? 0 : access.width(heat, stack); }
        @Override public int getBarColor(ItemStack stack) { return access == null ? 0 : access.color(heat, stack); }
        @Override public ItemStack createDefaultItem(ItemStack stack)
        {
            if (heat)
            {
                HeatComponent old = stack.get(HeatComponent.TYPE);
                if (old != null) stack.set(HeatComponent.TYPE, new HeatComponent(old.heatCapacity(), 0, 0));
            }
            else stack.remove(NestEgg.TYPE);
            return stack;
        }
    }
    public static <T extends Bar> T register(Identifier id, T bar) { return Registry.register(REGISTRY, id, bar); }
    static void bootstrap() {}
    static void setAccess(Access client) { access = client; }
    public static boolean checking() { return CHECKING.get(); }

    public static Bar getCustomBar(ItemStack stack)
    {
        if (stack.isEmpty() || checking()) return null;
        for (Bar bar : REGISTRY)
        {
            if (!bar.isBarVisible(stack)) continue;
            if (bar.overridesOtherBars()) return bar;
            try
            {
                CHECKING.set(true);
                if (!bar.createDefaultItem(stack.copy()).isBarVisible()) return bar;
            }
            finally { CHECKING.remove(); }
        }
        return null;
    }
    private BarSystem() {}
}
