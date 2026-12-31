/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Sneak-use a salad bowl to open the original five-ingredient preparation menu. */
final class Salad
{
    static final TagKey<Item> BOWLS = TagKey.create(Registries.ITEM, LFC.id("salad_bowls"));
    static final TagKey<Item> INGREDIENTS = TagKey.create(Registries.ITEM, LFC.id("usable_in_salad"));
    static MenuType<SaladMenu> TYPE;
    static BooleanSupplier suppressClientUse = () -> false;

    static void register()
    {
        TYPE = Registry.register(BuiltInRegistries.MENU, LFC.id("salad"),
            new MenuType<>((id, inventory) -> new SaladMenu(id, inventory, false), FeatureFlags.VANILLA_SET));
        final FoodProperties edible = new FoodProperties(0, 0, false);
        for (String nutrient : new String[]{"grain", "fruit", "vegetables", "protein", "dairy"})
            LFC.item("food/" + nutrient + "_salad", properties -> new FirepitSoupItem(properties.food(edible).component(SurvivalFood.TYPE, SurvivalFood.UNDATED)));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> open(player, level, hand));
        UseItemCallback.EVENT.register(Salad::open);
    }

    private static InteractionResult open(Player player, Level level, InteractionHand hand)
    {
        if (!player.isShiftKeyDown() || !player.getItemInHand(hand).is(BOWLS)) return InteractionResult.PASS;
        if (level.isClientSide() && suppressClientUse.getAsBoolean()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server)
            server.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new SaladMenu(id, inventory, true), Component.translatable("tfc.tooltip.salad")));
        return InteractionResult.SUCCESS;
    }
    private Salad() {}
}
