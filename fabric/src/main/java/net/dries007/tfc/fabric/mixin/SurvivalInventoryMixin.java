/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.dries007.tfc.fabric.SurvivalInventoryTabs;

@Mixin(InventoryScreen.class)
public abstract class SurvivalInventoryMixin extends AbstractRecipeBookScreen<InventoryMenu>
{
    protected SurvivalInventoryMixin(InventoryMenu menu, RecipeBookComponent<?> book, Inventory inventory, Component title)
    {
        super(menu, book, inventory, title);
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void lfc$background(GuiGraphicsExtractor gui, CallbackInfo ci)
    {
        SurvivalInventoryTabs.background((InventoryScreen) (Object) this, gui, leftPos, topPos);
    }

    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true)
    private void lfc$labels(GuiGraphicsExtractor gui, CallbackInfo ci)
    {
        if (SurvivalInventoryTabs.labels((InventoryScreen) (Object) this, gui)) ci.cancel();
    }
}
