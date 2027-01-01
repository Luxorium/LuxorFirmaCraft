/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.RenderShape;

/** Runs after resources are baked, before entering the first world. */
public final class ClientSelfTests
{
    public static void run(Minecraft client)
    {
        if (!SelfTests.ENABLED) return;
        final var models = client.getModelManager().getBlockStateModelSet();
        final Set<String> errors = new LinkedHashSet<>();
        int count = 0;
        for (var entry : BuiltInRegistries.BLOCK.entrySet())
        {
            var id = entry.getKey().identifier();
            if (!LFC.MOD_ID.equals(id.getNamespace())) continue;
            for (var state : entry.getValue().getStateDefinition().getPossibleStates())
            {
                if (state.getRenderShape() != RenderShape.MODEL) continue;
                count++;
                if (models.get(state) == models.missingModel()) errors.add("missing model for " + id);
                else if (models.getParticleMaterial(state).equals(models.missingModel().particleMaterial()))
                    errors.add("missing particle material for " + id);
            }
        }
        for (int i = 0; i < CreativeTabs.NAMES.length; i++)
        {
            var name = CreativeTabs.NAMES[i];
            if (BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(LFC.id(name)).isEmpty()
                || ("tfc.creative_mode_tab." + name).equals(I18n.get("tfc.creative_mode_tab." + name)))
                errors.add("missing creative tab, translation for " + name);
        }
        if (!errors.isEmpty()) throw new IllegalStateException("TFC asset errors (" + errors.size() + "): " + errors);
        LFC.LOGGER.info("Client self tests passed for {} rendered block states and {} tabs", count, CreativeTabs.NAMES.length);
    }

    // 26.4 only binds item components when a world is joined. Never build stacks at the title screen.
    static void checkContents()
    {
        if (!SelfTests.ENABLED) return;
        int count = 0;
        for (int i = 0; i < CreativeTabs.NAMES.length; i++)
        {
            var items = CreativeTabs.contents(i);
            if (items.isEmpty() || items.stream().anyMatch(net.minecraft.world.item.ItemStack::isEmpty))
                throw new IllegalStateException("Invalid contents for " + CreativeTabs.NAMES[i]);
            count += items.size();
        }
        LFC.LOGGER.info("Creative self tests passed for {} tab entries", count);
    }

    private ClientSelfTests() {}
}
