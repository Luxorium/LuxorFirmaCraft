/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.StandardRecipeHandler;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;

/** Use EMI's ordinary transfer path and the server's existing plan and ghost-pattern validation. */
record EmiTransfers<T extends AbstractContainerMenu>(String page, int inventory, int... targets) implements StandardRecipeHandler<T>
{
    static void register(EmiRegistry registry)
    {
        registry.addRecipeHandler(menu("firepit"), new EmiTransfers<>("heating", 7, 4));
        registry.addRecipeHandler(menu("grill"), new EmiTransfers<>("heating", 9, 4, 5, 6, 7, 8));
        registry.addRecipeHandler(menu("charcoal_forge"), new EmiTransfers<>("heating", ForgeData.SIZE, 5, 6, 7, 8, 9));
        registry.addRecipeHandler(menu("anvil"), new EmiTransfers<>("welding", 5, AnvilData.MAIN, AnvilData.SECOND, AnvilData.FLUX));
        registry.addRecipeHandler(menu("anvil"), new EmiTransfers<>("anvil", 5, AnvilData.MAIN));
        registry.addRecipeHandler(Sewing.menu, new EmiTransfers<>("sewing", SewingMenu.PLAYER_FIRST, 2, 3, 0));
    }

    @SuppressWarnings("unchecked")
    private static <T extends AbstractContainerMenu> MenuType<T> menu(String path)
    { return (MenuType<T>) BuiltInRegistries.MENU.getOptional(LFC.id(path)).orElseThrow(); }

    @Override public List<Slot> getInputSources(T menu)
    {
        return List.copyOf(menu.slots.subList(inventory, inventory + 36));
    }

    @Override public List<Slot> getCraftingSlots(T menu)
    {
        List<Slot> result = new ArrayList<>();
        for (int index : targets)
        {
            Slot slot = menu.getSlot(index);
            if (!page.equals("heating") || !slot.hasItem()) result.add(slot);
        }
        return result;
    }

    @Override public List<Slot> getCraftingSlots(EmiRecipe recipe, T menu)
    {
        if (!(menu instanceof SewingMenu)) return getCraftingSlots(menu);
        var result = new ArrayList<Slot>();
        int fabric = 2;
        for (var input : recipe.getInputs())
        {
            boolean yarn = input.getEmiStacks().stream().anyMatch(item -> item.getItemStack().is(Items.STRING)
                || menu.getSlot(0).mayPlace(item.getItemStack()));
            result.add(menu.getSlot(yarn ? 0 : fabric++));
        }
        return result;
    }

    @Override public boolean supportsRecipe(EmiRecipe recipe)
    {
        if (!(recipe instanceof EmiPage machine) || !machine.getCategory().getId().equals(LFC.id(page))) return false;
        if (machine.getBackingRecipe().value() instanceof FirepitHeatingRecipe heat && inventory != ForgeData.SIZE)
            return !heat.output().item().isEmpty() && heat.output().fluid().isEmpty();
        return true;
    }

    @Override public boolean canCraft(EmiRecipe recipe, EmiCraftContext<T> context)
    {
        var menu = context.getScreenHandler();
        if (!supportsRecipe(recipe) || getCraftingSlots(recipe, menu).size() < recipe.getInputs().size()) return false;
        if (menu instanceof AnvilMenu anvil)
        {
            var level = Minecraft.getInstance().level;
            if (level == null || anvil.tier(level) < ((EmiPage) recipe).tier()) return false;
        }
        var player = Minecraft.getInstance().player;
        if (player == null || player.containerMenu != menu || !menu.getCarried().isEmpty()) return false;
        for (var slot : getCraftingSlots(recipe, menu))
            if (slot.hasItem() && !slot.mayPickup(player)) return false;
        return StandardRecipeHandler.super.canCraft(recipe, context);
    }

    @Override public boolean craft(EmiRecipe recipe, EmiCraftContext<T> context)
    {
        if (!canCraft(recipe, context) || !StandardRecipeHandler.super.craft(recipe, context)) return false;
        var menu = context.getScreenHandler();
        if (page.equals("anvil") && ClientPlayNetworking.canSend(AnvilPlan.TYPE))
            ClientPlayNetworking.send(new AnvilPlan(menu.containerId, recipe.getId()));
        if (menu instanceof SewingMenu) showPattern(menu.containerId, recipe.getId());
        return true;
    }

    private static void showPattern(int container, Identifier id)
    {
        var client = Minecraft.getInstance();
        if (client.level == null || client.gameMode == null) return;
        var keys = client.level.recipeAccess().getSynchronizedRecipes().recipes().stream()
            .filter(holder -> holder.value() instanceof SewingRecipe)
            .map(holder -> holder.id().identifier()).sorted(Comparator.comparing(Identifier::toString)).toList();
        int index = keys.indexOf(id);
        if (index < 0) return;
        client.gameMode.handleInventoryButtonClick(container, SewingMenu.SHOW_RECIPES);
        for (int page = 0; page < index / SewingMenu.PAGE_SIZE; page++)
            client.gameMode.handleInventoryButtonClick(container, SewingMenu.PAGE_NEXT);
        client.gameMode.handleInventoryButtonClick(container, SewingMenu.RECIPE_BASE + index % SewingMenu.PAGE_SIZE);
    }
}
