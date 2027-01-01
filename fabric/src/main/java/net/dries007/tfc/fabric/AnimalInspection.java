/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueOutput;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Original TFC entity inspection text using the Fabric animals' live state. */
final class AnimalInspection
{
    private static final TagKey<EntityType<?>> LARGE_BAIT = TagKey.create(Registries.ENTITY_TYPE, LFC.id("needs_large_fishing_bait"));

    static void register(InspectionTips.Entities registry)
    {
        registry.register("animal", AnimalInspection::animal, LivestockAnimal.class);
        registry.register("horse", AnimalInspection::animal, HorsePort.class);
        registry.register("chested_horse", AnimalInspection::animal, DonkeyPort.class);
        registry.register("camel", AnimalInspection::animal, CamelPort.class);
        registry.register("rabbit", AnimalInspection::animal, RabbitAnimal.class);
        registry.register("wild_animal", AnimalInspection::wild, AgeableMob.class);
        registry.register("frog", AnimalInspection::frog, VanillaWildlife.FrogAnimal.class);
        registry.register("squid", AnimalInspection::squid, Squid.class);
        registry.register("fish", AnimalInspection::fish, WaterAnimal.class);
        registry.register("marine_fish", AnimalInspection::fish, net.minecraft.world.entity.animal.AgeableWaterCreature.class);
        registry.register("predator", AnimalInspection::predator, WildPredators.class);
        registry.register("pack_predator", AnimalInspection::pack, PackPredator.class);
        registry.register("ocelot", AnimalInspection::ocelot, VanillaWildlife.OcelotAnimal.class);
        registry.register("rabbit_variant", AnimalInspection::rabbit, Rabbit.class);
        registry.register("armadillo", AnimalInspection::armadillo, Armadillo.class);
        registry.register("fishing_hook", AnimalInspection::hook, PortFishingHook.class);
    }

    private static MutableComponent gender(boolean male)
    {
        return Component.translatable("tfc.enum.gender." + (male ? "male" : "female"));
    }

    private static String percent(float value)
    {
        return String.format(Locale.ROOT, "%.2f", Math.clamp(value, 0f, 1f) * 100);
    }

    private static Component familiarity(net.minecraft.world.entity.Entity entity, float value, boolean baby)
    {
        ChatFormatting style = !baby && value >= FamiliarityView.cap(entity) ? ChatFormatting.RED : value >= TFCConfig.server(entity.level()).familiarityDecayLimit.get().floatValue() ? ChatFormatting.WHITE : ChatFormatting.GRAY;
        return Component.translatable("tfc.jade.familiarity", percent(value)).withStyle(style);
    }

    private static Component delta(ServerLevel level, long playerTicks)
    {
        var server = level.getServer();
        float rate = server.clockManager().getInstance(server.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD)).rate();
        int daysInMonth = CalendarSystem.now(level).daysInMonth();
        long ticks = (long) (Math.max(0, playerTicks) * (double) rate);
        long hours = ticks / 1000, days = ticks / 24000;
        int minutes = (int) (ticks % 1000 * 60 / 1000);
        if (days == 0) return Component.translatable("tfc.tooltip.time_delta_hours_minutes", hours, String.format(Locale.ROOT, "%02d", minutes));
        long months = days / Math.max(1, daysInMonth), years = months / 12;
        if (months == 0) return Component.translatable("tfc.tooltip.time_delta_days", days);
        if (years == 0) return Component.translatable("tfc.tooltip.time_delta_months_days", months, days % daysInMonth);
        return Component.translatable("tfc.tooltip.time_delta_years_months_days", years, months % 12, days % daysInMonth);
    }

    private static void animal(Level level, Entity entity, net.minecraft.world.entity.player.Player player, Consumer<Component> out)
    {
        boolean male, baby, old, fertilized = false, ready = false;
        float familiarity;
        int size = -1, uses = 0, maxUses = 1, adultDays = 0;
        long birth = 0, pregnant = -1;
        int gestation = 0;
        String product = null;
        boolean server = level instanceof ServerLevel;
        long now = server ? CalendarSystem.playerTicks((ServerLevel) level) : 0;
        if (entity instanceof LivestockAnimal a)
        {
            male = a.male(); baby = a.isBaby(); old = a.old(); familiarity = a.familiarity(); size = a.geneticSize();
            if (server)
            {
                fertilized = a.fertilized; uses = a.uses; maxUses = a.elderlyUses(); birth = a.birthTick(); adultDays = a.adulthoodDays(); ready = a.readyToMate(now);
                if (a instanceof HerdAnimal herd)
                {
                    var data = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                    herd.saveWithoutId(data);
                    pregnant = data.buildResult().getLongOr("pregnant", -1); gestation = herd.gestationDays();
                }
            }
            if (a instanceof HerdAnimal herd)
            {
                if (herd.readyForShearing()) product = "wool";
                else if (!herd.species().equals("pig") && !herd.species().equals("sheep") && !herd.species().equals("alpaca") && !herd.species().equals("musk_ox")
                    && !male && !baby && !old && familiarity > herd.produceFamiliarity() && herd.hasWool()) product = "milk";
            }
            else if (a instanceof Poultry bird && server && bird.readyForEgg((ServerLevel) level)) product = "eggs";
        }
        else if (entity instanceof RabbitAnimal a)
        {
            male = a.male(); baby = a.isBaby(); old = a.old(); familiarity = a.familiarity();
            if (server) { size = a.geneticSize; fertilized = a.fertilized; uses = a.uses; maxUses = a.mammal().inner().uses().get(); birth = a.birth; adultDays = a.mammal().inner().adulthoodDays().get(); ready = a.ready(now); pregnant = a.pregnant; gestation = a.mammal().gestationDays().get(); }
        }
        else if (entity instanceof EquineMount mount && entity instanceof AgeableMob a)
        {
            EquineData data = mount.tfcAnimal(); male = data.male; baby = a.isBaby(); familiarity = data.familiarity;
            old = server ? data.lastAge == 2 : entity instanceof CamelPort camel && camel.isOld();
            if (server)
            {
                size = data.geneticSize; fertilized = data.fertilized; uses = data.uses; maxUses = data.mammal().inner().uses().get();
                birth = data.birth; adultDays = data.mammal().inner().adulthoodDays().get(); ready = data.ready(now); pregnant = data.pregnant; gestation = data.mammal().gestationDays().get();
            }
            if (entity instanceof CamelPort camel && camel.bactrian() && !baby && !old && familiarity > TFCConfig.server(level).bactrianCamelConfig.produceFamiliarity().get().floatValue() && camel.hasWool()) product = "wool";
        }
        else return;

        MutableComponent line = gender(male);
        if (server && fertilized) line.append(", ").append(Component.translatable("tfc.tooltip.fertilized"));
        line.append(", ").append(familiarity(entity, familiarity, baby)); out.accept(line);
        if (size >= 0) out.accept(Component.translatable("tfc.jade.animal_size", size));
        if (product != null) outProduct(out, product);
        if (server && ready) out.accept(Component.translatable("tfc.jade.can_mate"));
        if (old) out.accept(Component.translatable("tfc.jade.old_animal"));
        else if (server && baby) out.accept(Component.translatable("tfc.jade.adulthood_progress", delta((ServerLevel) level, adultDays * LivestockAnimal.DEFAULT_DAY + birth - now)));
        else if (server) out.accept(Component.translatable("tfc.jade.animal_wear", Math.min(100, Math.round(100f * (uses >= maxUses ? .99f : (float) uses / Math.max(1, maxUses)))) + "%"));
        if (server && pregnant > 0)
        {
            CalendarDate date = CalendarSystem.now((ServerLevel) level);
            out.accept(Component.translatable("tfc.tooltip.animal.pregnant", entity.getName()));
            out.accept(Component.translatable("tfc.jade.gestation_time_left", delta((ServerLevel) level, (gestation + pregnant - date.totalDays()) * 24000)));
        }
        if (entity instanceof EquineMount)
        {
            if (familiarity >= .15f) out.accept(Component.translatable("tfc.jade.may_ride_horse"));
            if (entity instanceof HorsePort horse)
                out.accept(Component.translatable("tfc.jade.variant_and_markings", Component.translatable("tfc.enum.horse_variant." + horse.getVariant().getSerializedName()), Component.translatable("tfc.enum.markings." + horse.getMarkings().name().toLowerCase(Locale.ROOT))));
            if (entity instanceof DonkeyPort donkey && !donkey.pack().isEmpty()) packContents(donkey.pack(), out);
        }
    }

    private static void outProduct(Consumer<Component> out, String product) { out.accept(Component.translatable("tfc.jade.product." + product).withStyle(ChatFormatting.GREEN)); }

    private static void packContents(ItemStack stack, Consumer<Component> out)
    {
        MutableComponent text = stack.getHoverName().copy();
        var storage = ContainerItemContext.withConstant(stack).find(FluidStorage.ITEM);
        if (storage != null) for (var view : storage)
        {
            if (!view.isResourceBlank() && view.getAmount() > 0)
            {
                long amount = view.getAmount() * 1000 / FluidConstants.BUCKET;
                text.append(", ").append(Component.translatable("tfc.tooltip.fluid_units_of", amount, net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getName(view.getResource())));
                break;
            }
        }
        out.accept(text);
    }

    private static void wild(Level level, Entity entity, net.minecraft.world.entity.player.Player player, Consumer<Component> out)
    {
        boolean male;
        if (entity instanceof WildPrey a) male = a.male();
        else if (entity instanceof WildPredators a) male = a.male();
        else if (entity instanceof AmphibiousAnimals a) male = a.male();
        else if (entity instanceof MarinePenguin a) male = a.male();
        else return;
        boolean baby = ((AgeableMob) entity).isBaby();
        if (!male || !baby) out.accept(gender(male));
        if (baby) out.accept(Component.translatable("tfc.jade.juvenile"));
    }

    private static void frog(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof VanillaWildlife.FrogAnimal frog) { out.accept(gender(frog.male())); out.accept(Component.translatable("tfc.jade.familiarity", percent(frog.familiarity()))); } }
    private static void ocelot(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof VanillaWildlife.OcelotAnimal cat) out.accept(Component.translatable("tfc.jade.familiarity", percent(cat.familiarity()))); }
    private static void pack(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof PackPredator wolf) { out.accept(Component.translatable("tfc.jade.pack_respect", wolf.respect())); if (wolf.tamable()) out.accept(Component.translatable("tfc.jade.familiarity", percent(wolf.familiarity()))); } }
    private static void predator(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof WildPredators animal) out.accept(Component.translatable(animal.diurnal() ? "tfc.jade.diurnal" : "tfc.jade.nocturnal")); }
    private static void squid(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof MarineAnimals.InkSquid || e instanceof MarineAnimals.GlowInkSquid) out.accept(Component.translatable("tfc.jade.squid_size", (int) Math.ceil(((Squid) e).getScale() / 5f * 128f))); }
    private static void fish(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    {
        boolean fresh = e instanceof FreshwaterFishes.Fish || e instanceof MarineAnimals.Manatee;
        boolean salt = e instanceof AquaticExtras.MarineCod || e instanceof AquaticExtras.MarineTropical || e instanceof AquaticExtras.MarinePuffer || e instanceof AquaticExtras.Jelly || e instanceof MarineAnimals.MarineDolphin;
        if (e instanceof AquaticExtras.Critter) { fresh = e.getType() == AquaticExtras.TYPES.get("crayfish"); salt = !fresh; }
        if (e instanceof MarineAnimals.InkSquid || e instanceof MarineAnimals.GlowInkSquid) { fresh = true; salt = true; }
        if (salt) out.accept(Component.translatable("tfc.jade.saltwater"));
        if (fresh) out.accept(Component.translatable("tfc.jade.freshwater"));
        if ((fresh || salt) && e.getType().builtInRegistryHolder().is(LARGE_BAIT)) out.accept(Component.translatable("tfc.jade.large_bait"));
    }
    private static void rabbit(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    { if (e instanceof Rabbit rabbit) out.accept(Component.translatable("tfc.enum.rabbit_variant." + rabbit.getVariant().getSerializedName())); }
    private static void armadillo(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    {
        if (e instanceof VanillaWildlife.ArmadilloAnimal animal)
        {
            out.accept(gender(animal.male()));
            if (animal.isBaby()) out.accept(Component.translatable("tfc.jade.juvenile"));
            else if (l instanceof ServerLevel server) out.accept(Component.translatable("tfc.jade.next_scute_time", delta(server, animal.produced + 30L * 1200 - CalendarSystem.playerTicks(server))));
        }
    }
    private static void hook(Level l, Entity e, net.minecraft.world.entity.player.Player p, Consumer<Component> out)
    {
        if (e instanceof PortFishingHook hook)
        {
            if (hook.getHookedIn() != null) out.accept(Component.translatable("tfc.jade.hooked", hook.getHookedIn().getName()));
            if (!hook.bait().isEmpty()) out.accept(Component.translatable("tfc.jade.bait", hook.bait().getHoverName()));
        }
    }
    private AnimalInspection() {}
}
