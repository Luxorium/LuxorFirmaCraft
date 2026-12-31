/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.util.data;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.dries007.tfc.fabric.LFC;
import net.dries007.tfc.fabric.SurvivalFood;
import net.dries007.tfc.fabric.common.entities.Fauna;
import net.dries007.tfc.fabric.common.component.food.FoodDefinition;
import net.dries007.tfc.fabric.common.component.heat.HeatDefinition;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.recipes.RecipeHelpers;
import net.dries007.tfc.fabric.network.DataManagerSyncPacket;
import net.dries007.tfc.fabric.util.climate.ClimateRange;
import net.dries007.tfc.fabric.util.collections.IndirectHashCollection;

public final class DataManagers
{
    public static final ResourceKey<Registry<DataManager<?>>> KEY = ResourceKey.createRegistryKey(LFC.id("data_manager"));
    public static final Registry<DataManager<?>> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();

    private static final DataManager<FoodDefinition> FOOD = new DataManager<>(LFC.id("food"), FoodDefinition.CODEC, FoodDefinition.STREAM_CODEC);
    private static final DataManager<HeatDefinition> HEAT = new DataManager<>(LFC.id("item_heat"), HeatDefinition.CODEC, HeatDefinition.STREAM_CODEC);
    private static final IndirectHashCollection<Item, HeatDefinition> HEAT_CACHE = IndirectHashCollection.create(r -> RecipeHelpers.itemKeys(r.ingredient()), HEAT::getValues);

    public static HeatDefinition heat(ItemStack stack)
    {
        return RecipeHelpers.getRecipe(HEAT_CACHE, stack, stack.getItem());
    }

    public static void register()
    {
        register(EntityDamageResistance.MANAGER);
        register(ItemDamageResistance.MANAGER);
        register(KnappingType.MANAGER);
        register(FOOD);
        register(Drinkable.MANAGER);
        register(LampFuel.MANAGER);
        register(FluidHeat.MANAGER);
        register(Support.MANAGER);
        register(Fauna.MANAGER);
        register(Fertilizer.MANAGER);
        register(Fuel.MANAGER);
        register(ItemSizeManager.MANAGER);
        register(ClimateRange.MANAGER);
        register(Deposit.MANAGER);
        register(HEAT);

        PayloadTypeRegistry.clientboundPlay().register(DataManagerSyncPacket.TYPE, DataManagerSyncPacket.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> refresh());
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) refresh();
        });
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> {
            if (ServerPlayNetworking.canSend(player, DataManagerSyncPacket.TYPE))
                ServerPlayNetworking.send(player, new DataManagerSyncPacket());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
    }

    public static void refresh()
    {
        IndirectHashCollection.reloadAllCaches();
        Support.updateMaximumSupportRange();
        FluidHeat.updateCache();
        SurvivalFood.refresh(FOOD.getValues());
    }

    public static void clear()
    {
        IndirectHashCollection.clearAllCaches();
        SurvivalFood.refresh(java.util.List.of());
    }

    private static void register(DataManager<?> manager)
    {
        final var id = LFC.id(manager.getName());
        Registry.register(REGISTRY, id, manager);
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id, manager);
    }
}
