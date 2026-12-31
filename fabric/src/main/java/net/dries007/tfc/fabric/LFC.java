/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
        item(path, props -> new BlockItem(block, props.useBlockDescriptionPrefix()));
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
        final Item item = Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
        ITEMS.put(path, item);
        return item;
    }

    @Override
    public void onInitialize()
    {
        DataManagers.register();
        Stone.register();
        Ores.register();
        Metals.register();
        Knapping.register();
        Pottery.register();
        Casting.register();
        CalendarSystem.register();
        Survival.register();
        Vegetation.register();
        Firepit.register();
        Geology.register();
        FieldGuide.register();

        addTab("wood", "wood/log/oak", "Wood", "wood/");
        addTab("plants", "plant/bluegrass", "Plants", "plant/", "seeds/");
        addTab("earth", "rock/raw/granite", "Rocks", "rock/");
        addTab("ores", "ore/normal_native_copper", "Ores and Minerals", "ore/", "deposit/");
        addTab("metals", "metal/ingot/copper", "Metals", "metal/");
        addTab("foods", "food/red_apple", "Food and Drinks", "food/");
        addTab("equipment", "stone/axe/igneous_intrusive", "Tools and Materials");
        CATEGORIZED.clear();
        LOGGER.info("LuxorFirmaCraft Fabric initialized with {} items and {} blocks", ITEMS.size(), BLOCKS.size());
    }

    private static final Set<Item> CATEGORIZED = new HashSet<>();

    private static void addTab(String name, String icon, String title, String... prefixes)
    {
        final List<Item> contents = new ArrayList<>();
        ITEMS.forEach((path, entry) -> {
            if (prefixes.length == 0)
            {
                if (!path.equals("pan/filled") && !CATEGORIZED.contains(entry)) contents.add(entry);
                return;
            }
            for (String prefix : prefixes)
            {
                if (path.startsWith(prefix))
                {
                    contents.add(entry);
                    CATEGORIZED.add(entry);
                    break;
                }
            }
        });
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id(name), FabricCreativeModeTab.builder()
            .title(Component.literal("LuxorFirmaCraft · " + title))
            .icon(() -> new ItemStack(item(icon)))
            .displayItems((parameters, output) -> contents.forEach(output::accept))
            .build());
    }
}
