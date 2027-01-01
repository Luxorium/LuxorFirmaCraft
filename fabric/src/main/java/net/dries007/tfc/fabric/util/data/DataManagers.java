/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.util.data;

import java.util.Collections;
import java.util.HashSet;
import java.util.WeakHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;

import net.dries007.tfc.fabric.ItemDefaults;
import net.dries007.tfc.fabric.LFC;
import net.dries007.tfc.fabric.SurvivalFood;
import net.dries007.tfc.fabric.common.entities.Fauna;
import net.dries007.tfc.fabric.common.component.food.FoodDefinition;
import net.dries007.tfc.fabric.common.component.heat.HeatDefinition;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.recipes.RecipeHelpers;
import net.dries007.tfc.fabric.common.recipes.ingredients.KeyedIngredient;
import net.dries007.tfc.fabric.util.climate.ClimateRange;
import net.dries007.tfc.fabric.util.collections.IndirectHashCollection;

public final class DataManagers
{
    public static final ResourceKey<Registry<DataManager<?>>> KEY = ResourceKey.createRegistryKey(LFC.id("data_manager"));
    public static final Registry<DataManager<?>> REGISTRY = FabricRegistryBuilder.create(KEY).attribute(RegistryAttribute.SYNCED).buildAndRegister();

    private static final Map<MinecraftServer, SyncState> SYNC = new ConcurrentHashMap<>();

    // World creation keeps the loaded recipes but may reopen the resource packs before starting
    // the integrated server. Associate each successful load with its actual data listeners.
    private static final Map<RecipeManager, ResourceManager> SOURCES = Collections.synchronizedMap(new WeakHashMap<>());

    public static void bind(RecipeManager recipes, ResourceManager resources)
    {
        SOURCES.put(recipes, resources);
    }

    public static ResourceManager source(MinecraftServer server)
    {
        return SOURCES.getOrDefault(server.getRecipeManager(), server.getResourceManager());
    }

    private static final class SyncState
    {
        final Set<ServerPlayer> pending = new HashSet<>();
        int reloads;
    }

    private static SyncState syncState(MinecraftServer server)
    {
        return SYNC.computeIfAbsent(server, key -> new SyncState());
    }

    private static final DataManager<FoodDefinition> FOOD = new DataManager<>(LFC.id("food"), FoodDefinition.CODEC, FoodDefinition.STREAM_CODEC);
    private static final DataManager<HeatDefinition> HEAT = new DataManager<>(LFC.id("item_heat"), HeatDefinition.CODEC, HeatDefinition.STREAM_CODEC);
    private static final IndirectHashCollection<Item, HeatDefinition> HEAT_CACHE = IndirectHashCollection.create(r -> KeyedIngredient.of(r.ingredient()).keys(), HEAT::getValues);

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

        PayloadTypeRegistry.clientboundPlay().register(DeferredDataManagerPacket.TYPE, DeferredDataManagerPacket.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            syncState(server);
            commit(source(server), true);
        });
        ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> syncState(server).reloads++);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            try
            {
                if (success) commit(source(server), false);
            }
            finally
            {
                final SyncState state = syncState(server);
                if (state.reloads > 0) state.reloads--;
            }
        });
        // Vanilla queues the tag packet after this callback. Send on the next
        // tick so client packet processing applies those tags first.
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register((player, joined) -> syncState(player.level().getServer()).pending.add(player));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            final SyncState state = SYNC.get(server);
            if (state != null && state.reloads == 0)
            {
                final var iterator = state.pending.iterator();
                while (iterator.hasNext())
                {
                    final ServerPlayer player = iterator.next();
                    if (server.getPlayerList().getPlayer(player.getUUID()) != player)
                    {
                        iterator.remove();
                    }
                    else if (ServerPlayNetworking.canSend(player, DeferredDataManagerPacket.TYPE))
                    {
                        ServerPlayNetworking.send(player, new DeferredDataManagerPacket());
                        // Stacks the client already holds were made before it knew their limits.
                        player.containerMenu.sendAllDataToRemote();
                        iterator.remove();
                    }
                }
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SYNC.remove(server);
            SOURCES.remove(server.getRecipeManager());
            if (SYNC.isEmpty())
            {
                REGISTRY.forEach(DataManager::discardStaged);
                clear();
            }
        });
    }

    private static void commit(ResourceManager resources, boolean required)
    {
        final boolean any = REGISTRY.stream().anyMatch(manager -> manager.hasStaged(resources));
        if (!any)
        {
            if (required) throw new IllegalStateException("No staged data manager definitions for server resources");
            return;
        }
        if (REGISTRY.stream().anyMatch(manager -> !manager.hasStaged(resources)))
            throw new IllegalStateException("Incomplete staged data manager reload");
        if (FluidHeat.MANAGER.getStaged(resources, FluidHeat.UNKNOWN_ID) == null)
            throw new IllegalStateException("Missing required tfc:unknown fluid heat definition");
        REGISTRY.forEach(manager -> manager.commitStaged(resources));
        refresh();
    }

    public static void refresh()
    {
        IndirectHashCollection.reloadAllCaches();
        Support.updateMaximumSupportRange();
        FluidHeat.updateCache();
        SurvivalFood.refresh(FOOD.getValues());
        ItemDefaults.apply();
    }

    public static void clear()
    {
        REGISTRY.forEach(DataManager::clearValues);
        IndirectHashCollection.clearAllCaches();
        Support.updateMaximumSupportRange();
        FluidHeat.clearCache();
        SurvivalFood.refresh(java.util.List.of());
    }

    private static void register(DataManager<?> manager)
    {
        final var id = LFC.id(manager.getName());
        Registry.register(REGISTRY, id, manager);
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(id, manager);
    }
}
