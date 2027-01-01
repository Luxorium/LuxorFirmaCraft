/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.shaders;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Filter optional targets before Mixin tries to read their classes. */
public final class ShaderMixinPlugin implements IMixinConfigPlugin
{
    @Override
    public boolean shouldApplyMixin(String target, String mixin)
    {
        return switch (mixin.substring(mixin.lastIndexOf('.') + 1))
        {
            case "IrisBlockIdsMixin" -> FabricLoader.getInstance().isModLoaded("iris");
            case "SodiumFluidJoinMixin" -> FabricLoader.getInstance().isModLoaded("sodium");
            default -> false;
        };
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String name, IMixinInfo mixin) {}
    @Override public void postApply(String target, ClassNode node, String name, IMixinInfo mixin) {}
}
