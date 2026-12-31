/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.stream.IntStream;
import mezz.jei.api.fabric.constants.FabricTypes;
import mezz.jei.api.recipe.transfer.IRecipeTransferContext;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.recipe.transfer.IRecipeTransferInfo;
import mezz.jei.api.recipe.types.IRecipeHolderType;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.crafting.RecipeHolder;

/** The recipe viewer's move-items button for TFC devices. */
final class JeiTransfers
{
    @SuppressWarnings("unchecked")
    private static <C extends AbstractContainerMenu> MenuType<C> menu(String name) { return (MenuType<C>) BuiltInRegistries.MENU.getValue(LFC.id(name)); }

    static void register(IRecipeTransferRegistration registry)
    {
        final IRecipeTransferHandlerHelper helper = registry.getTransferHelper();
        registry.addRecipeTransferHandler(FirepitMenu.class, JeiTransfers.<FirepitMenu>menu("firepit"), JeiIntegration.HEATING, 4, 1, 7, 36);
        registry.addRecipeTransferHandler(FirepitGrillMenu.class, JeiTransfers.<FirepitGrillMenu>menu("grill"), JeiIntegration.HEATING, 4, 5, 9, 36);
        registry.addRecipeTransferHandler(CrucibleMenu.class, JeiTransfers.<CrucibleMenu>menu("crucible"), JeiIntegration.HEATING, 0, 9, 10, 36);
        itemsOnly(registry, new Info<>(CrucibleMenu.class, menu("crucible"), JeiIntegration.CASTING, 10, new int[] {9}, (menu, recipe) -> null));

        final int[] anvil = {AnvilData.MAIN, AnvilData.SECOND, AnvilData.FLUX};
        registry.addRecipeTransferHandler(new Info<>(AnvilMenu.class, menu("anvil"), JeiIntegration.WELDING, 5, anvil,
            (menu, recipe) -> tier(helper, menu, recipe.value().tier(), "tfc.jei.transfer.error.anvil_welding_tier_too_low")));
        final var work = helper.createUnregisteredRecipeTransferHandler(new Info<>(AnvilMenu.class, menu("anvil"), JeiIntegration.ANVIL, 5, anvil,
            (menu, recipe) -> tier(helper, menu, recipe.value().tier(), "tfc.jei.transfer.error.anvil_forging_tier_too_low")));
        registry.addRecipeTransferHandler(new Wrapped<>(work) {
            @Override public IRecipeTransferError transferRecipe(IRecipeTransferContext<RecipeHolder<AnvilRecipe>, AnvilMenu> context, boolean transfer)
            {
                final IRecipeTransferError error = handler.transferRecipe(context, transfer);
                if (error == null && transfer && ClientPlayNetworking.canSend(AnvilPlan.TYPE))
                    ClientPlayNetworking.send(new AnvilPlan(context.getContainer().containerId, context.getRecipe().id().identifier()));
                return error;
            }
        }, JeiIntegration.ANVIL);

        for (IRecipeHolderType<PotMachineRecipe> type : List.of(JeiIntegration.SIMPLE_POT, JeiIntegration.SOUP_POT, JeiIntegration.JAM_POT))
            itemsOnly(registry, new Info<>(FirepitPotMenu.class, menu("pot"), type, 9, new int[] {4, 5, 6, 7, 8}, (menu, recipe) -> pot(helper, menu, recipe.value().value())));
        // Instant barrel recipes happen as soon as the item is in, so only sealed ones are offered.
        itemsOnly(registry, new Info<>(BarrelMenu.class, menu("barrel"), JeiIntegration.SEALED_BARREL, 3, new int[] {2},
            (menu, recipe) -> menu.sealed() ? helper.createInternalError() : null));
    }

    private static IRecipeTransferError tier(IRecipeTransferHandlerHelper helper, AnvilMenu menu, int tier, String message)
    {
        final var level = Minecraft.getInstance().level;
        return level != null && menu.tier(level) >= tier ? null : helper.createUserErrorWithTooltip(Component.translatable(message));
    }

    private static IRecipeTransferError pot(IRecipeTransferHandlerHelper helper, FirepitPotMenu menu, FirepitPotRecipes.Recipe recipe)
    {
        final var level = Minecraft.getInstance().level;
        if (level == null) return helper.createInternalError();
        if (menu.locked.get() != 0) return helper.createUserErrorWithTooltip(Component.translatable("tfc.jei.transfer.error.pot_started"));
        final var fluid = menu.visibleFluid(level);
        final Component name = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getName(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(
            menu.fluid.get() > 0 ? fluid : BuiltInRegistries.FLUID.getValue(recipe.fluid())));
        if (menu.fluid.get() > 0 && !BuiltInRegistries.FLUID.getKey(fluid).equals(recipe.fluid()))
            return helper.createUserErrorWithTooltip(Component.translatable("tfc.jei.transfer.error.pot_wrong_fluid", name));
        return menu.fluid.get() >= recipe.fluidMb() ? null
            : helper.createUserErrorWithTooltip(Component.translatable("tfc.jei.transfer.error.pot_not_enough_fluid", recipe.fluidMb() - menu.fluid.get(), name));
    }

    /** Leaves fluid slots out, because the button can only move items. */
    private static <C extends AbstractContainerMenu, R> void itemsOnly(IRecipeTransferRegistration registry, IRecipeTransferInfo<C, R> info)
    {
        final IRecipeTransferHandlerHelper helper = registry.getTransferHelper();
        registry.addRecipeTransferHandler(new Wrapped<>(helper.createUnregisteredRecipeTransferHandler(info)) {
            @Override public IRecipeTransferError transferRecipe(IRecipeTransferContext<R, C> context, boolean transfer)
            {
                final var slots = context.getRecipeSlots().getSlotViews().stream().filter(slot -> slot.getIngredients(FabricTypes.FLUID_STACK).findAny().isEmpty()).toList();
                return handler.transferRecipe(helper.createRecipeTransferContext(context.getScreen(), context.getRecipe(), context.getRecipeType(),
                    helper.createRecipeSlotsView(slots), context.getPlayer(), context.isMaxTransfer(), context::completeRecipeTransfer), transfer);
            }
        }, info.getRecipeType());
    }

    private abstract static class Wrapped<C extends AbstractContainerMenu, R> implements IRecipeTransferHandler<C, R>
    {
        protected final IRecipeTransferHandler<C, R> handler;
        Wrapped(IRecipeTransferHandler<C, R> handler) { this.handler = handler; }
        @Override public Class<? extends C> getContainerClass() { return handler.getContainerClass(); }
        @Override public Optional<MenuType<C>> getMenuType() { return handler.getMenuType(); }
        @Override public IRecipeType<R> getRecipeType() { return handler.getRecipeType(); }
    }

    private record Info<C extends AbstractContainerMenu, R>(Class<C> type, MenuType<C> menu, IRecipeType<R> recipe, int inventory, int[] inputs,
                                                            BiFunction<C, R, IRecipeTransferError> problem) implements IRecipeTransferInfo<C, R>
    {
        @Override public Class<? extends C> getContainerClass() { return type; }
        @Override public Optional<MenuType<C>> getMenuType() { return Optional.of(menu); }
        @Override public IRecipeType<R> getRecipeType() { return recipe; }
        @Override public boolean canHandle(C container, R value) { return problem.apply(container, value) == null; }
        @Override public IRecipeTransferError getHandlingError(C container, R value) { return problem.apply(container, value); }
        @Override public List<Slot> getRecipeSlots(C container, R value) { return IntStream.of(inputs).mapToObj(container::getSlot).toList(); }
        @Override public List<Slot> getInventorySlots(C container, R value) { return IntStream.range(inventory, inventory + 36).mapToObj(container::getSlot).toList(); }
    }

    private JeiTransfers() {}
}
