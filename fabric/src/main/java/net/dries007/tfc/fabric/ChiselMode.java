/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.fabricmc.fabric.api.event.registry.RegistryAttribute;
import net.minecraft.core.DefaultedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Registry-backed chisel modes; addons may register a mode with its own placement behavior. */
public abstract class ChiselMode
{
    public static final ResourceKey<Registry<ChiselMode>> KEY=ResourceKey.createRegistryKey(LFC.id("chisel_mode"));
    public static final DefaultedRegistry<ChiselMode> REGISTRY=FabricRegistryBuilder.createDefaulted(KEY,LFC.id("smooth"))
        .attribute(RegistryAttribute.SYNCED).buildAndRegister();
    public static final ChiselMode SMOOTH=register(LFC.id("smooth"),new ChiselMode(0) {
        @Override public BlockState modify(BlockState original,BlockState result,UseOnContext context) { return result; }
    });
    public static final ChiselMode SLAB=register(LFC.id("slab"),new ChiselMode(100) {
        @Override public void createHotbarIcon(HotbarIconCallback callback) { callback.accept(LFC.id("textures/gui/icons/overlay.png"), 40, 58); }
        @Override public BlockState modify(BlockState original,BlockState result,UseOnContext context)
        {
            if(!(result.getBlock() instanceof SlabBlock)) return null;
            Direction face=context.getClickedFace();
            boolean bottom=face!=Direction.DOWN && (face==Direction.UP || context.getClickLocation().y-context.getClickedPos().getY()<=0.5);
            return StoneFluidBlock.fillForPlacement(result.setValue(SlabBlock.TYPE,bottom ? SlabType.BOTTOM : SlabType.TOP),original.getFluidState());
        }
    });
    public static final ChiselMode STAIR=register(LFC.id("stair"),new ChiselMode(200) {
        @Override public void createHotbarIcon(HotbarIconCallback callback) { callback.accept(LFC.id("textures/gui/icons/overlay.png"), 20, 58); }
        @Override public BlockState modify(BlockState original,BlockState result,UseOnContext context)
        {
            if(!(result.getBlock() instanceof StairBlock)) return result;
            BlockState placed=result.getBlock().getStateForPlacement(new BlockPlaceContext(context) {
                @Override public net.minecraft.core.BlockPos getClickedPos() { return context.getClickedPos(); }
            });
            return placed==null ? null : StoneFluidBlock.fillForPlacement(placed,original.getFluidState());
        }
    });
    private final int priority;
    protected ChiselMode(int priority) { this.priority=priority; }
    public static <T extends ChiselMode> T register(Identifier id,T mode) { return Registry.register(REGISTRY,id,mode); }
    static void bootstrap() { }
    public final int priority() { return priority; }
    public final Identifier id() { return REGISTRY.getKey(this); }
    public final net.minecraft.network.chat.Component displayName()
    {
        return net.minecraft.network.chat.Component.translatableWithFallback(id().toLanguageKey("chisel_mode"), getSerializedName());
    }

    public final String getSerializedName() { return id().getPath(); }
    public final ChiselMode next()
    {
        List<ChiselMode> ordered=REGISTRY.stream().sorted(Comparator.comparingInt(ChiselMode::priority).thenComparing(mode->mode.id().toString())).toList();
        int index=ordered.indexOf(this);
        return ordered.get(index<0 ? 0 : (index+1)%ordered.size());
    }
    @FunctionalInterface public interface HotbarIconCallback { void accept(Identifier texture, int u, int v); }
    public void createHotbarIcon(HotbarIconCallback callback) { callback.accept(LFC.id("textures/gui/icons/overlay.png"), 0, 58); }
    /** Return null when the input fluid or target cannot be placed. */
    public abstract BlockState modify(BlockState original,BlockState result,UseOnContext context);
}
