/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;

import net.dries007.tfc.fabric.util.data.DataManagers;

public final class LFC implements ModInitializer
{
    public static final String MOD_ID = "tfc";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Item> ITEMS = new LinkedHashMap<>();

    public static Identifier id(String path)
    {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    public static Block block(String path)
    {
        return Objects.requireNonNull(BLOCKS.get(path), path);
    }

    public static Item item(String path)
    {
        return Objects.requireNonNull(ITEMS.get(path), path);
    }

    public static Block block(String path, Function<BlockBehaviour.Properties, ? extends Block> factory)
    {
        final Block block = blockOnly(path, factory);
        item(path, props -> {
            if (path.startsWith("metal/"))
            {
                final String metal = path.substring(path.lastIndexOf('/') + 1).replaceFirst("_(slab|stairs)$", "");
                props.rarity(Metals.rarity(metal));
            }
            return new BlockItem(block, props.useBlockDescriptionPrefix());
        });
        return block;
    }

    public static Block blockOnly(String path, Function<BlockBehaviour.Properties, ? extends Block> factory)
    {
        final ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(path));
        final Block block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(BlockBehaviour.Properties.of().setId(key)));
        BLOCKS.put(path, block);
        return block;
    }

    public static Item item(String path, Function<Item.Properties, ? extends Item> factory)
    {
        final ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(path));
        final Item item = Registry.register(BuiltInRegistries.ITEM, key, factory.apply(ItemLines.describe(path, new Item.Properties().setId(key))));
        ITEMS.put(path, item);
        return item;
    }

    @Override
    public void onInitialize()
    {
        ConfigSync.register();
        net.dries007.tfc.fabric.world.biome.TFCBiomes.bootstrap();
        FoodTraits.bootstrap();
        CustomRecipeIngredients.register();
        LootFlags.register();
        DataManagers.register();
        LegacyChunkData.register();
        GeneratedChunkData.register();
        RiverWater.register();
        SeaIce.register();
        Liquids.register();
        Stone.register();
        Hydrothermal.register();
        Soils.register();
        ChiselMaterials.register();
        Crops.register();
        Ores.register();
        Gems.register();
        Metals.register();
        MetalUtilityPort.register();
        PortFishingHook.register();
        FishingAdvancements.register();
        HeatingComponents.register();
        ClimateInstruments.register();
        ArmorPort.register();
        ForgingBonus.register();
        RecipeOutput.register();
        AnvilBlock.register();
        Knapping.register();
        AdvancedShapedRecipe.register();
        AdvancedShapelessRecipe.register();
        OreToolRecipe.onAssembly(AdvancedShapedRecipe::copyForging);
        Pottery.register();
        TFCBuckets.register();
        LobsterTrap.register();
        Buoy.register();
        ThrownJavelin.register();
        IngotPiles.register();
        PowderKeg.register();
        GlassBottles.register();
        Jars.register();
        BasketItem.register();
        Glasswork.register();
        Casting.register();
        Bells.register();
        FoodCombiningRecipe.register();
        CastingCraftingRecipe.register();
        Crucible.register();
        CalendarSystem.register();
        SurvivalWeather.register();
        GroundCover.register();
        RecipeMeal.register();
        ClimateModels.register();
        BarSystem.bootstrap();
        FamiliarityView.bootstrap();
        Survival.register();
        SurvivalInfoMenus.register();
        Salad.register();
        WorkbenchMenu.register();
        InkEffects.register();
        AquaticPlants.register();
        BerryPlants.register();
        Vegetation.register();
        WeatherPiles.register();
        WeatherSnow.register();
        WeatherClientClimate.register();
        DonkeyPort.register();
        FreshwaterFishes.register();
        MarineAnimals.register();
        TFCBrain.register();
        Bison.register();
        HideItems.register();
        PeatAndThatch.register();
        NestBox.register();
        Poultry.register();
        WildPrey.register();
        WildPredators.register();
        PackPredator.register();
        CrocodileAnimal.register();
        PestAnimal.register();
        VanillaWildlife.register();
        RabbitAnimal.register();
        AmphibiousAnimals.register();
        GlowArrow.register();
        Seat.register();
        RopeKnot.register();
        block("golden_bamboo_block", p -> new GoldenBambooBlock(p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_YELLOW)
            .instrument(net.minecraft.world.level.block.state.properties.NoteBlockInstrument.BASS).strength(2).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.BAMBOO_WOOD).ignitedByLava()));
        HerdAnimal.register();
        PetAnimal.register();
        SpawnFauna.register();
        Composter.register();
        FlowerCutting.register();
        ScrapingBlock.register();
        Vane.register();
        SteelPump.register();
        Firepit.register();
        Forge.register();
        StoneFlammability.register();
        Geology.register();
        WorldTypes.register();
        MollisolArea.register();
        Erosion.register();
        Hydrology.register();
        TFCWorldCommands.register();
        FieldGuide.register();
        Particles.register();
        WorldRules.register();
        AnvilPlan.register();
        RecipeSync.register();

        // These are plain register(name) declarations in the source TFCItems.
        for (String name : new String[]{"blank_disc", "blubber", "pure_nitrogen", "pure_phosphorus", "pure_potassium", "soot"})
            item(name, Item::new);
        TFCSounds.registerRemaining();
        CreativeTabs.register();
        Dispensers.register();
        HotPaths.register();
        SelfTests.register();
        LOGGER.info("LuxorFirmaCraft Fabric initialized with {} items and {} blocks", ITEMS.size(), BLOCKS.size());
    }
}
