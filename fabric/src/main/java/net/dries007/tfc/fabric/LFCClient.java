/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.dries007.tfc.fabric.util.data.DeferredDataManagerPacket;
import net.dries007.tfc.fabric.util.data.DataManagers;

public final class LFCClient implements ClientModInitializer
{
    @Override
    public void onInitializeClient()
    {
        ClientPlayNetworking.registerGlobalReceiver(DeferredDataManagerPacket.TYPE, (packet, context) -> {
            if (context.player().connection.getConnection().isMemoryConnection()) return;
            packet.handle(context.player().level().registryAccess());
            DataManagers.refresh();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (!handler.getConnection().isMemoryConnection()) DataManagers.clear();
        });
        RiverColors.register();
        LiquidClient.register();
        SoilColors.register();
        StoneFallingClient.register();
        AquaticClient.register();
        VegetationColors.register();
        PlantSeasonClient.register();
        DonkeyClient.register();
        FreshwaterFishesClient.register();
        MarineAnimalsClient.register();
        FishingHookClient.register();
        WildPreyClient.register();
        WildPredatorsClient.register();
        HerdClient.register();
        PestClient.register();
        WildlifeClient.register();
        PetClient.register();
        JavelinClient.register();
        BuoyClient.register();
        BisonClient.register();
        WoodChestClient.register();
        WoodSluiceClient.register();
        MechanicalClient.register();
        VaneClient.register();
        WattleClient.register();
        ScrapingRenderer.register();
        NestClient.register();
        PoultryClient.register();
        MechanicalCrankClient.register();
        TripHammerClient.register();
        BellowsClient.register();
        WoodStorageClient.register();
        WoodSignsClient.register();
        WoodVehiclesClient.register();
        ForgingBonusClient.register();
        AnvilClient.register();
        AnvilRenderer.register();
        BarrelClient.register();
        LoomClient.register();
        SewingClient.register();
        ScribingClient.register();
        KnappingClient.register();
        OreProspectingClient.register();
        PotteryClient.register();
        TFCBucketsClient.register();
        BellsClient.register();
        IngotPilesClient.register();
        PeatAndThatchClient.register();
        PowderKegClient.register();
        KilnConfigClient.register();
        SurvivalClient.register();
        SaladClient.register();
        WorkbenchClient.register();
        MetalClient.register();
        CastingClient.register();
        MoldTableClient.register();
        GlassPourClient.register();
        DeviceContentsClient.register();
        JugConfigClient.register();
        HeatConfigClient.register();
        FirepitClient.register();
        FireboxClient.register();
        BlastFurnaceClient.register();
        FirepitGrillClient.register();
        FirepitGrillRenderer.register();
        FirepitPotClient.register();
        FirepitPotRenderer.register();
        ForgeClient.register();
        CrucibleClient.register();
        ClimateInstrumentsClient.register();
        FieldGuideClient.register();
        ParticlesClient.register();
        WeatherView.register();
        ItemLooksClient.register();
        net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(LFC.id("vanilla_names"),
            net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("tfc").orElseThrow(),
            net.minecraft.network.chat.Component.literal("TerraFirmaCraft names"), net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.ALWAYS_ENABLED);
        final java.time.LocalDate today = java.time.LocalDate.now();
        if (today.getMonthValue() == 12 && today.getDayOfMonth() >= 24 && today.getDayOfMonth() <= 26)
            net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(LFC.id("christmas"),
                net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("tfc").orElseThrow(),
                net.minecraft.network.chat.Component.literal("TerraFirmaCraft Christmas trees"), net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.ALWAYS_ENABLED);
    }
}
