/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3fc;

/** Item models that change with heat and use, javelins held in the hand, and the heat and egg bars. */
public final class ItemLooksClient
{
    static final float MAX_VISIBLE_HEAT = 1600;
    private static final Map<Item, Float> MELTS = new IdentityHashMap<>();
    private static List<FirepitHeatingRecipe> heating = List.of();

    private record Heat() implements RangeSelectItemModelProperty
    {
        static final MapCodec<Heat> CODEC = MapCodec.unit(new Heat());
        @Override public float get(ItemStack stack, ClientLevel level, ItemOwner owner, int seed) { return Math.clamp(temperature(stack) / MAX_VISIBLE_HEAT, 0f, 1f); }
        @Override public MapCodec<Heat> type() { return CODEC; }
    }
    private record Throwing() implements ConditionalItemModelProperty
    {
        static final MapCodec<Throwing> CODEC = MapCodec.unit(new Throwing());
        @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context)
        { return entity != null && (entity.isUsingItem() && entity.getUseItem() == stack || entity instanceof Monster monster && monster.isAggressive()); }
        @Override public MapCodec<Throwing> type() { return CODEC; }
    }
    private record Blocking() implements ConditionalItemModelProperty
    {
        static final MapCodec<Blocking> CODEC = MapCodec.unit(new Blocking());
        @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context)
        { return entity instanceof net.minecraft.world.entity.player.Player && entity.isUsingItem() && entity.getUseItem() == stack; }
        @Override public MapCodec<Blocking> type() { return CODEC; }
    }
    private record HandstoneDamaged() implements ConditionalItemModelProperty
    {
        static final MapCodec<HandstoneDamaged> CODEC = MapCodec.unit(new HandstoneDamaged());
        @Override public boolean get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context)
        { return handstoneDamaged(stack); }
        @Override public MapCodec<HandstoneDamaged> type() { return CODEC; }
    }
    static boolean handstoneDamaged(ItemStack stack)
    { return stack.getDamageValue() > stack.getMaxDamage() - 10; }

    private record TrimPalette() implements net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty<Identifier>
    {
        static final MapCodec<TrimPalette> CODEC = MapCodec.unit(new TrimPalette());
        static final Type<TrimPalette, Identifier> TYPE = Type.create(CODEC, Identifier.CODEC);
        @Override public Identifier get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context)
        { return trimPalette(stack); }
        @Override public com.mojang.serialization.Codec<Identifier> valueCodec() { return Identifier.CODEC; }
        @Override public Type<TrimPalette, Identifier> type() { return TYPE; }
    }
    static Identifier trimPalette(ItemStack stack)
    {
        final var trim = stack.get(net.minecraft.core.component.DataComponents.TRIM);
        return trim == null ? null : trim.material().value().paletteId();
    }

    private record Javelin(Identifier texture) implements NoDataSpecialModelRenderer.Unbaked
    {
        static final MapCodec<Javelin> CODEC = Identifier.CODEC.fieldOf("texture").xmap(Javelin::new, Javelin::texture);
        @Override public MapCodec<Javelin> type() { return CODEC; }
        @Override public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context)
        {
            final Model.Simple model = new Model.Simple(JavelinClient.model().bakeRoot(), RenderTypes::entitySolid);
            return new NoDataSpecialModelRenderer() {
                @Override public void submit(PoseStack pose, SubmitNodeCollector collector, int light, int overlay, boolean foil, int outline)
                { collector.submitModel(model, Unit.INSTANCE, pose, foil ? RenderTypes.entitySolidGlint(texture) : RenderTypes.entitySolid(texture), light, overlay, outline); }
                @Override public void getExtents(Consumer<Vector3fc> output) { model.root().getExtentsForGui(new PoseStack(), output); }
            };
        }
    }

    static void register()
    {
        BarSystem.setAccess(new BarSystem.Access() {
            @Override public boolean visible(boolean heat, ItemStack stack)
            { return Minecraft.getInstance().isSameThread() && (heat ? SurvivalHudConfig.heatBars && temperature(stack) > 0 : eggWidth(stack) >= 0); }
            @Override public int width(boolean heat, ItemStack stack)
            { return heat ? Math.clamp(Math.round(13f * temperature(stack) / target(stack)), 1, 13) : eggWidth(stack); }
            @Override public int color(boolean heat, ItemStack stack) { return heat ? heatColor(temperature(stack)) : 0xffaa00; }
        });
        Registry.register(BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, LFC.id("heat"), Heat.CODEC);
        Registry.register(BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE, LFC.id("throwing"), Throwing.CODEC);
        Registry.register(BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE, LFC.id("blocking"), Blocking.CODEC);
        Registry.register(BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE, LFC.id("handstone_damaged"), HandstoneDamaged.CODEC);
        Registry.register(BuiltInClientRegistries.SELECT_ITEM_MODEL_PROPERTY_TYPE, LFC.id("trim_palette"), TrimPalette.TYPE);
        Registry.register(BuiltInClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, LFC.id("javelin"), Javelin.CODEC);
    }

    static void accept(List<FirepitHeatingRecipe> recipes) { heating = recipes; MELTS.clear(); }

    static float temperature(ItemStack stack)
    {
        final HeatComponent heat = stack.get(HeatComponent.TYPE);
        final var player = Minecraft.getInstance().player;
        if (heat == null || player == null) return 0;
        return heat.temperature(stack, CalendarSystem.snapshot(player).map(CalendarSystem.Snapshot::playerTicks).orElse(player.level().getGameTime()));
    }

    /** The temperature that melts or cooks this item, which fills its heat bar. */
    private static float target(ItemStack stack)
    {
        return MELTS.computeIfAbsent(stack.getItem(), item -> {
            final var input = new FirepitHeatingRecipe.Input(stack);
            for (FirepitHeatingRecipe recipe : heating) if (recipe.matches(input, Minecraft.getInstance().level)) return recipe.temperature();
            return MAX_VISIBLE_HEAT;
        });
    }

    /** Whether the item is about to melt away with nothing solid left behind. */
    static boolean lostAt(ItemStack stack, float temperature)
    {
        final var level = Minecraft.getInstance().level;
        if (level == null) return false;
        final boolean glass = stack.has(GlassOperations.TYPE);
        final var input = new FirepitHeatingRecipe.Input(stack);
        for (FirepitHeatingRecipe recipe : heating)
            if (recipe.matches(input, level)) return glass ? temperature / 0.8f > recipe.temperature() : temperature > 0.9f * recipe.temperature() && recipe.output().item().isEmpty();
        return false;
    }

    private static int eggWidth(ItemStack stack)
    {
        final NestEgg egg = stack.get(NestEgg.TYPE);
        final var player = Minecraft.getInstance().player;
        if (egg == null || !egg.fertilized() || player == null) return -1;
        final long day = CalendarSystem.clientDate(player).map(CalendarDate::totalDays).orElse(egg.hatchDay());
        return Math.round(13f * (8 - Math.clamp((int) (egg.hatchDay() - day), 0, 8)) / 8);
    }

    public static int barWidth(ItemStack stack)
    {
        if (!Minecraft.getInstance().isSameThread()) return -1;
        BarSystem.Bar bar = BarSystem.getCustomBar(stack);
        return bar == null ? -1 : Math.clamp(bar.getBarWidth(stack), 0, BarSystem.Bar.WIDTH);
    }

    public static int barColor(ItemStack stack)
    {
        if (!Minecraft.getInstance().isSameThread()) return 0;
        BarSystem.Bar bar = BarSystem.getCustomBar(stack);
        return bar == null ? 0 : bar.getBarColor(stack);
    }

    private static int heatColor(float heat)
    { return heat < 480 ? 0xaaaaaa : heat < 730 ? 0xaa0000 : heat < 930 ? 0xff5555 : heat < 1100 ? 0xffaa00 : heat < 1400 ? 0xffff55 : 0xffffff; }

    private ItemLooksClient() {}
}
