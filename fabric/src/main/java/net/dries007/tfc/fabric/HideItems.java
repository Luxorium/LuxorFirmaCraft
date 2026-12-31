/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.item.Item;

/** Original hide, treated-hide and oil-straining net item IDs. */
final class HideItems
{
    static void register()
    {
        for (String size : new String[] {"small", "medium", "large"})
            for (String stage : new String[] {"raw", "soaked", "scraped", "prepared", "sheepskin"})
            {
                String id = size + "_" + stage + "_hide";
                // Bison registers this existing item and uses it in its loot.
                if (!id.equals("large_raw_hide")) LFC.item(id, Item::new);
            }
        LFC.item("treated_hide", Item::new);
        LFC.item("jute_net", Item::new);
        LFC.item("dirty_jute_net", Item::new);
    }
    private HideItems() {}
}
