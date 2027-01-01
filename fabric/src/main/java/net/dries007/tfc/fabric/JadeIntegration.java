/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import snownee.jade.api.Accessor;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.harvest.ToolTier;
import snownee.jade.api.harvest.ToolTypeRegistry;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Fabric Jade plugin. The server computes measurements for unsynced devices and timers. */
public final class JadeIntegration implements IWailaPlugin
{
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> LINES =
        ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(128));

    @Override
    public void register(IWailaCommonRegistration registry)
    {
        InspectionTips.blocks((name, tip, type) -> registry.registerBlockDataProvider(new BlockProvider(LFC.id(name), tip), type));
        AnimalInspection.register((name, tip, type) -> registry.registerEntityDataProvider(new EntityProvider(LFC.id(name), tip), type));
    }

    @Override
    public void registerClient(IWailaClientRegistration registry)
    {
        InspectionTips.blocks((name, tip, type) -> registry.registerBlockComponent(new BlockView(new BlockProvider(LFC.id(name), tip)), type));
        AnimalInspection.register((name, tip, type) -> registry.registerEntityComponent(new EntityView(new EntityProvider(LFC.id(name), tip)), type));
        registry.addHarvestPlugin(JadeIntegration::registerToolHandlers);
        // The vanilla scute timer does not describe TFC armadillos.
        registry.addTooltipCollectedCallback((box, accessor) -> {
            if (accessor instanceof EntityAccessor entity && entity.getEntity() instanceof VanillaWildlife.ArmadilloAnimal)
                box.getTooltip().remove(JadeIds.MC_NEXT_ENTITY_DROP);
        });
    }

    static void registerToolHandlers(ToolTypeRegistry registry)
    {
        for (String type : List.of("pickaxe", "axe", "shovel", "hoe", "sword", "glass_saw"))
        {
            final Identifier id = JadeIds.JADE(type);
            if (type.equals("glass_saw") && registry.get(id) == null) registry.type(id);
            registry.modifyType(id, tools -> {
                // Jade may create a type, invoke this callback, and only then add its own tiers.
                // Keep tiers from other mods regardless of registration order.
                tools.tierAddedCallbacks().add((tool, key, tier) -> {
                    if (key.getNamespace().equals("minecraft")) tool.removeTier(tier);
                });
                for (var tier : List.copyOf(tools.tiers()))
                    if (tier.getUid().getNamespace().equals("minecraft")) tools.removeTier(tier);
                if (type.equals("sword")) tools.addTier(tool("stone/knife/sedimentary"));
                else if (type.equals("glass_saw")) tools.addTier(tool("gem_saw"));
                else
                {
                    if (!type.equals("pickaxe")) tools.addTier(tool("stone/" + type + "/sedimentary"));
                    for (String metal : List.of("copper", "bronze", "steel", "black_steel"))
                        tools.addTier(tool("metal/" + type + "/" + metal));
                }
            });
        }
    }

    private static ToolTier tool(String path)
    {
        return ToolTier.item(BuiltInRegistries.ITEM.getOptional(LFC.id(path)).orElseThrow());
    }

    private interface Provider<A extends Accessor<?>> extends IServerDataProvider<A>
    {
        void collect(A access, Consumer<Component> tooltip);

        @Override
        default void appendServerData(CompoundTag data, A accessor)
        {
            final List<Component> lines = new ArrayList<>();
            collect(accessor, lines::add);
            if (!lines.isEmpty()) data.put(getUid().toString(), accessor.encodeAsNbt(LINES, lines));
        }

        default void display(ITooltip output, A accessor)
        {
            final var serialized = accessor.getServerData().get(getUid().toString());
            if (serialized != null) accessor.decodeFromNbt(LINES, serialized).ifPresent(output::addAll);
            else if (!accessor.isServerConnected()) collect(accessor, output::add);
        }
    }

    private record BlockProvider(Identifier getUid, InspectionTips.BlockTip tooltip) implements Provider<BlockAccessor>
    {
        @Override
        public boolean shouldRequestData(BlockAccessor access)
        {
            // Generic hoe and sapling providers must not make every block request server data.
            return switch (getUid.getPath())
            {
                case "fruit_tree_sapling" -> access.getBlock() instanceof BerryBranch.Sapling || access.getBlock() instanceof BananaPlants.Sapling;
                case "hoe_overlay" -> access.getBlockEntity() != null && TFCConfig.CLIENT.showHoeOverlaysInInfoMods.get();
                default -> true;
            };
        }

        @Override
        public void collect(BlockAccessor access, Consumer<Component> output)
        {
            tooltip.display(access.getLevel(), access.getBlockState(), access.getPosition(), access.getBlockEntity(), access.getPlayer(), output);
        }
    }

    private record BlockView(BlockProvider data) implements IBlockComponentProvider
    {
        @Override
        public Identifier getUid() { return data.getUid(); }

        @Override
        public void appendTooltip(ITooltip output, BlockAccessor access, IPluginConfig config)
        {
            if (!getUid().getPath().equals("hoe_overlay") || TFCConfig.CLIENT.showHoeOverlaysInInfoMods.get()) data.display(output, access);
        }
    }

    private record EntityProvider(Identifier getUid, InspectionTips.EntityTip tooltip) implements Provider<EntityAccessor>
    {
        @Override
        public void collect(EntityAccessor access, Consumer<Component> output)
        {
            tooltip.display(access.getLevel(), access.getEntity(), access.getPlayer(), output);
        }
    }

    private record EntityView(EntityProvider data) implements IEntityComponentProvider
    {
        @Override
        public Identifier getUid() { return data.getUid(); }

        @Override
        public void appendTooltip(ITooltip output, EntityAccessor access, IPluginConfig config)
        {
            data.display(output, access);
        }
    }
}
