/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.resources.Identifier;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Preloads pack-specified models for client renderers through Fabric's model registry. */
public final class AdditionalSpecialModels
{
    private static final Map<Identifier, ExtraModelKey<BlockStateModel>> KEYS = new ConcurrentHashMap<>();

    static void register()
    {
        ModelLoadingPlugin.register(context -> {
            for (String name : TFCConfig.CLIENT.additionalSpecialModels.get())
            {
                final Identifier id = Identifier.tryParse(name);
                if (id == null) continue;
                final var key = KEYS.computeIfAbsent(id, ignored -> ExtraModelKey.create(() -> "tfc special model " + id));
                context.addModel(key, SimpleUnbakedExtraModel.blockStateModel(id));
            }
        });
    }

    /** Returns a configured model after the client resource reload, or null when it was not configured. */
    public static BlockStateModel get(Identifier id)
    {
        final var key = KEYS.get(id);
        return key == null ? null : Minecraft.getInstance().getModelManager().getModel(key);
    }

    private AdditionalSpecialModels() {}
}
