/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** TFC creative categories, retaining upstream names and material ordering. */
final class CreativeTabs
{
    static final String[] NAMES={"00_tfc_building_blocks","01_tfc_colored_blocks","02_tfc_natural_blocks","03_tfc_flora_crops","04_tfc_functional_blocks","05_tfc_tools_utilities","06_tfc_combat","07_tfc_foods_drinks","08_tfc_metals_ingredients","09_tfc_spawn_eggs"};
    static final String[] ICONS={"rock/chiseled/shale","ceramic/large_vessel/cyan","clay_grass/aridisol","plant/king_fern","wood/barrel/ash","metal/saw/steel","metal/javelin/red_steel","food/green_apple","metal/ingot/black_bronze","spawn_egg/caribou"};
    static final String[] WOODS="acacia ash aspen birch blackwood chestnut douglas_fir hickory kapok mangrove maple oak palm pine rosewood sequoia spruce sycamore white_cedar willow".split(" ");
    static final String[] ROCKS="granite diorite gabbro shale claystone limestone conglomerate dolomite chert chalk tuff rhyolite basalt andesite dacite quartzite slate phyllite schist gneiss marble".split(" ");
    static final String[] METALS="bismuth bismuth_bronze black_bronze bronze brass copper gold nickel rose_gold silver tin zinc sterling_silver wrought_iron cast_iron pig_iron steel black_steel blue_steel red_steel weak_steel weak_blue_steel weak_red_steel high_carbon_steel high_carbon_black_steel high_carbon_blue_steel high_carbon_red_steel unknown".split(" ");
    static final String[] COLORS="white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split(" ");
    static final String[] SOILS="entisol aridisol oxisol fluvisol andisol podzol alfisol mollisol".split(" ");
    static final String[] FOODS="blackberry blueberry bunchberry cloudberry cranberry elderberry gooseberry raspberry snowberry strawberry wintergreen_berry banana cherry green_apple lemon olive orange peach plum red_apple melon_slice barley barley_grain barley_dough barley_flour barley_bread barley_bread_sandwich barley_bread_jam_sandwich maize maize_grain maize_dough maize_flour maize_bread maize_bread_sandwich maize_bread_jam_sandwich oat oat_grain oat_dough oat_flour oat_bread oat_bread_sandwich oat_bread_jam_sandwich rye rye_grain rye_dough rye_flour rye_bread rye_bread_sandwich rye_bread_jam_sandwich rice rice_grain rice_dough rice_flour rice_bread rice_bread_sandwich rice_bread_jam_sandwich cooked_rice wheat wheat_grain wheat_dough wheat_flour wheat_bread wheat_bread_sandwich wheat_bread_jam_sandwich beet cabbage carrot garlic green_bean green_bell_pepper onion potato baked_potato red_bell_pepper soybean sugarcane squash tomato yellow_bell_pepper cassava cooked_cassava lentil cooked_lentil peanut radish pumpkin_chunks cheese cooked_egg boiled_egg fresh_seaweed dried_seaweed cattail_root taro_root dried_kelp beef pork chicken quail mutton bear horse_meat pheasant grouse turkey peafowl venison bison wolf rabbit fox hyena duck chevon gran_feline turtle camelidae armadillo frog_legs cod tropical_fish calamari shellfish bluegill crappie lake_trout largemouth_bass rainbow_trout salmon smallmouth_bass red_piranha pacu peacock_bass spotted_gudgeon tilapia muksun arctic_char burbot northern_pike cooked_beef cooked_pork cooked_chicken cooked_quail cooked_mutton cooked_bear cooked_horse_meat cooked_pheasant cooked_turkey cooked_peafowl cooked_grouse cooked_venison cooked_bison cooked_wolf cooked_rabbit cooked_fox cooked_hyena cooked_duck cooked_chevon cooked_camelidae cooked_armadillo cooked_frog_legs cooked_gran_feline cooked_turtle cooked_cod cooked_tropical_fish cooked_calamari cooked_shellfish cooked_bluegill cooked_crappie cooked_lake_trout cooked_largemouth_bass cooked_rainbow_trout cooked_salmon cooked_smallmouth_bass cooked_arctic_char cooked_burbot cooked_muksun cooked_northern_pike cooked_pacu cooked_peacock_bass cooked_red_piranha cooked_spotted_gudgeon cooked_tilapia".split(" ");
    static final String[] FRUITS="blackberry blueberry bunchberry cloudberry cranberry elderberry gooseberry raspberry snowberry strawberry wintergreen_berry banana cherry green_apple lemon olive orange peach plum red_apple melon_slice peanut".split(" ");
    static final String[] GRADED="native_copper native_gold hematite native_silver cassiterite bismuthinite garnierite malachite magnetite limonite sphalerite tetrahedrite".split(" ");
    static final String[] ORES="gypsum cinnabar cryolite borax graphite saltpeter sulfur sylvite amethyst diamond emerald lapis_lazuli opal pyrite ruby sapphire topaz".split(" ");
    static final String[] PLANTS="athyrium_fern canna goldenrod pampas_grass perovskia rose beachgrass bluegrass bromegrass fountain_grass manatee_grass orchard_grass ryegrass scutch_grass star_grass timothy_grass raddia_grass red_oat_grass anemone_green anemone_purple anemone_large_orange anemone_large_purple barnacles mussels starfish allium anthurium arrowhead azalea badderlocks barrel_cactus bear_grass bird_nest_fern blood_lily blue_ginger blue_orchid bur_reed buttercup butterfly_milkweed black_orchid calendula cattail cobblestone_lichen coontail cordgrass cornflower dandelion dead_bush desert_flame dry_grass duckweed edelweiss eel_grass elegant_sunburst_lichen fan_palm field_horsetail foxglove grape_hyacinth green_algae gutweed guzmania heliconia heather hibiscus houstonia kangaroo_paw king_fern kinnikinnick labrador_tea lady_fern laminaria licorice_fern artists_conk lily_of_the_valley lilac lotus maiden_pink marigold meads_milkweed milfoil morning_glory mountain_hullwort moss moss_campion nasturtium ostrich_fern oxeye_daisy palash penwortel philodendron phragmite pickerelweed pistia poppy prickly_pear prickly_pear_purple primrose pulsatilla qantu ramirezella ramunda red_algae reindeer_lichen red_sealing_wax_palm sacred_datura sagebrush sago saguaro_fruit sapphire_tower sargassum sea_lavender sea_palm shawiash silken_pincushion_cactus silver_bromeliad silver_spurflower snapdragon_pink snapdragon_red snapdragon_white snapdragon_yellow strelitzia sunflower switchgrass sword_fern tall_fescue_grass tank_bromeliad toquilla_palm trillium tropical_milkweed tulip_orange tulip_pink tulip_red tulip_white turtle_grass vriesea water_canna white_water_lily purple_water_lily yellow_water_lily water_taro yellow_saxifrage yucca hanging_vines_plant hanging_vines spanish_moss_plant spanish_moss liana_plant liana flame_vine_plant flame_vine tree_fern_plant tree_fern cycad_plant cycad arundo_plant arundo dry_phragmite_plant dry_phragmite winged_kelp_plant winged_kelp leafy_kelp_plant leafy_kelp giant_kelp_plant giant_kelp_flower ivy jungle_vines saguaro_plant saguaro golden_bamboo golden_bamboo_sapling".split(" ");
    static final String[] CROPS="cassava green_bean lentil peanut soybean barley oat rye maize wheat rice beet cabbage carrot garlic onion potato squash tomato red_bell_pepper yellow_bell_pepper pumpkin melon canola radish alfalfa jute papyrus sugarcane".split(" ");
    private static Item item(String id) { return BuiltInRegistries.ITEM.get(Identifier.parse(id.indexOf(':')<0 ? "tfc:"+id : id)).map(h->h.value()).orElse(null); }
    private static ItemStack icon(int tab) { Item result=item(ICONS[tab]); if(result==null && tab==9) result=item("spawn_egg/bison"); return result==null ? ItemStack.EMPTY : new ItemStack(result); }
    static void register()
    {
        for(int i=0;i<NAMES.length;i++) {
            final int tab=i;
            Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,LFC.id(NAMES[i]),FabricCreativeModeTab.builder()
                .title(Component.translatable("tfc.creative_mode_tab."+NAMES[i])).icon(()->icon(tab))
                .displayItems((parameters,output)->contents(tab).forEach(output::accept)).build());
        }
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.REDSTONE_BLOCKS).register(output -> {
            for(String id:new String[]{"brass_bell","bronze_bell","wood/barrel/oak","wood/clutch/oak","vane","anemometer","calendar_clock","thermometer"}) {
                Item found=item(id); if(found!=null && output.getDisplayStacks().stream().noneMatch(s->s.is(found))) output.accept(found);
            }
        });
    }
    private static final class Entries {
        final Map<Item,List<ItemStack>> seen=new LinkedHashMap<>();
        final List<ItemStack> values=new ArrayList<>();
        void add(ItemStack stack) { if(stack.isEmpty()) return; var same=seen.computeIfAbsent(stack.getItem(),k->new ArrayList<>()); if(same.stream().anyMatch(s->ItemStack.isSameItemSameComponents(s,stack))) return; same.add(stack); values.add(stack); }
        void add(String path) { Item found=item(path); if(found!=null) add(new ItemStack(found)); }
        void ids(String paths) { for(String p:paths.split(" ")) if(!p.isEmpty()) add(p); }
        void fluidBuckets() { for(var entry:BuiltInRegistries.FLUID.entrySet()) if(entry.getKey().identifier().getNamespace().equals("tfc")) BuiltInRegistries.ITEM.get(entry.getValue().getBucket()).ifPresent(holder->add(new ItemStack(holder.value()))); }
        void prefix(String prefix) { BuiltInRegistries.ITEM.entrySet().stream().filter(e->e.getKey().identifier().getNamespace().equals("tfc") && e.getKey().identifier().getPath().startsWith(prefix)).sorted(java.util.Comparator.comparing(e->e.getKey().identifier().toString())).forEach(e->add(new ItemStack(e.getValue()))); }
    }
    static List<ItemStack> contents(int tab) {
        Entries e=new Entries();
        switch(tab) {
            case 0 -> building(e); case 1 -> colored(e); case 2 -> natural(e); case 3 -> flora(e); case 4 -> functional(e); case 5 -> tools(e); case 6 -> combat(e); case 7 -> foods(e); case 8 -> ingredients(e); case 9 -> e.prefix("spawn_egg/"); default -> throw new IllegalArgumentException("tab "+tab);
        }
        return e.values;
    }
    private static void building(Entries e) {
        for(String w:WOODS) {
            for(String k:new String[]{"log","wood","stripped_log","stripped_wood","support","planks"}) e.add("wood/"+k+"/"+w);
            e.add("wood/planks/"+w+"_stairs"); e.add("wood/planks/"+w+"_slab");
            if(w.equals("palm")) e.ids("wood/planks/palm_mosaic wood/planks/palm_mosaic_stairs wood/planks/palm_mosaic_slab");
            for(String k:new String[]{"log_fence","fence","fence_gate","door","trapdoor","pressure_plate","button"}) e.add("wood/"+k+"/"+w);
        }
        e.ids("golden_bamboo_block minecraft:bamboo_block");
        for(String rock:ROCKS) for(String kind:new String[]{"raw","cobble","mossy_cobble","bricks","cracked_bricks","mossy_bricks","smooth","chiseled","aqueduct","pressure_plate","button"}) {
            String base="rock/"+kind+"/"+rock; e.add(base); for(String shape:new String[]{"_stairs","_slab","_wall"}) e.add(base+shape);
        }
        e.ids("minecraft:bricks minecraft:brick_stairs minecraft:brick_slab minecraft:brick_wall wattle wattle/unstained thatch aggregate minecraft:clay minecraft:terracotta fire_clay_block alabaster/raw alabaster/bricks alabaster/polished");
        for(String soil:SOILS) { String p="mud_bricks/"+soil; e.add(p); for(String s:new String[]{"_stairs","_slab","_wall"}) e.add(p+s); }
        e.add("smooth_mud_bricks"); e.prefix("sandstone/");
        for(String metal:METALS) {
            for(String suffix:new String[]{"","_slab","_stairs"}) for(String kind:new String[]{"block","exposed_block","weathered_block","oxidized_block"}) e.add("metal/"+kind+"/"+metal+suffix);
            for(String kind:new String[]{"grate","exposed_grate","weathered_grate","oxidized_grate","bars","chain","trapdoor"}) e.add("metal/"+kind+"/"+metal);
        }
    }
    private static void colored(Entries e) {
        e.ids("wattle wattle/unstained"); for(String c:COLORS) e.add("wattle/"+c); e.ids("alabaster/raw alabaster/bricks alabaster/polished");
        for(String color:COLORS) for(String kind:new String[]{"raw","bricks","polished"}) {String p="alabaster/"+kind+"/"+color; e.add(p); if(!kind.equals("raw")) for(String shape:new String[]{"_stairs","_slab","_wall"}) e.add(p+shape);}
        e.add("ceramic/vessel"); for(String c:COLORS) e.add("ceramic/"+c+"_glazed_vessel"); e.add("ceramic/large_vessel"); for(String c:COLORS) e.add("ceramic/large_vessel/"+c); e.add("candle"); for(String c:COLORS) e.add("candle/"+c); for(String c:COLORS) e.add("windmill_blade/"+c);
        for(String color:COLORS) e.add("bucket/"+color+"_dye");
        for(String kind:new String[]{"wool","carpet","terracotta","concrete","concrete_powder","glazed_terracotta","stained_glass","stained_glass_pane","bed","banner"}) {
            if(kind.equals("terracotta")) e.add("minecraft:terracotta"); if(kind.equals("concrete_powder")) e.add("aggregate"); if(kind.equals("stained_glass")) e.ids("minecraft:glass minecraft:tinted_glass");
            for(String color:new String[]{"white","light_gray","gray","black","brown","red","orange","yellow","lime","green","cyan","light_blue","blue","purple","magenta","pink"}) e.add("minecraft:"+color+"_"+kind);
        }
    }
    private static void natural(Entries e) {
        for(String soil:SOILS) for(String type:new String[]{"dirt","duff","mud","clay","clay_duff","rooted_dirt","coarse_dirt","grass","clay_grass"}) e.add(type+"/"+soil);
        e.ids("peat peat_grass white_kaolin_clay pink_kaolin_clay red_kaolin_clay kaolin_clay_grass hardened_clay");
        for(String c:new String[]{"brown","white","black","red","yellow","green","pink"}) e.add("sand/"+c);
        for(String rock:ROCKS) for(String type:new String[]{"hardened","spike","raw","cobble","mossy_cobble","gravel","loose","mossy_loose"}) e.add("rock/"+type+"/"+rock);
        for(String ore:GRADED) e.add("ore/small_"+ore); for(String ore:ORES) e.add("ore/"+ore);
        for(String ore:new String[]{"native_copper","cassiterite","native_silver","native_gold"}) for(String rock:ROCKS) e.add("deposit/"+ore+"/"+rock);
        for(String ore:GRADED) for(String rock:ROCKS) for(String grade:new String[]{"poor","normal","rich"}) e.add("ore/"+grade+"_"+ore+"/"+rock);
        for(String ore:ORES) for(String rock:ROCKS) e.add("ore/"+ore+"/"+rock); e.prefix("magma/");
        e.ids("hydrothermal_vent lignite bituminous_coal halite calcite icicle minecraft:ice sea_ice minecraft:packed_ice minecraft:blue_ice"); e.prefix("groundcover/"); e.ids("minecraft:water_bucket bucket/salt_water bucket/spring_water minecraft:lava_bucket");
    }
    private static void flora(Entries e) {
        for(String plant:PLANTS) e.add("plant/"+plant); e.ids("minecraft:bamboo sea_pickle");
        for(String w:WOODS) { e.add("wood/sapling/"+w); e.add("plant/"+w+"_krummholz"); for(String k:new String[]{"leaves","fallen_leaves","twig"}) e.add("wood/"+k+"/"+w); }
        for(String crop:CROPS) {e.add("wild_crop/"+crop); if(crop.equals("pumpkin") || crop.equals("melon")) e.add(crop); e.add("seeds/"+crop);}
        for(String berry:new String[]{"blackberry","raspberry","blueberry","elderberry","snowberry","bunchberry","gooseberry","cloudberry","strawberry","wintergreen_berry","cranberry"}) e.add("plant/"+berry+"_bush");
        for(String fruit:new String[]{"cherry","green_apple","lemon","olive","orange","peach","plum","red_apple"}) {e.add("plant/"+fruit+"_sapling"); e.add("plant/"+fruit+"_leaves");} e.add("plant/banana_sapling"); e.prefix("coral/"); e.add("tree_roots");
    }
    private static void functional(Entries e) {
        e.ids("torch dead_torch"); for(String m:METALS) e.add("metal/lamp/"+m); e.ids("bucket/canola_oil bucket/olive_oil"); for(String m:METALS) e.add("metal/anvil/"+m);
        e.ids("thatch_bed firepit wrought_iron_grill grill pot ceramic/pot stove stove_pot powderkeg ceramic/bowl minecraft:bowl minecraft:flower_pot minecraft:decorated_pot quern handstone bronze_bell brass_bell minecraft:bell metal/block/brass creative_motor");
        e.prefix("windmill_blade/"); e.ids("rustic_windmill_blade lattice_windmill_blade crankshaft trip_hammer power_loom steel_pipe steel_pump vane anemometer calendar_clock thermometer"); e.prefix("buoy/");
        e.ids("lobster_trap bellows crucible channel mold_table bloomery blast_furnace composter nest_box minecraft:carved_pumpkin jack_o_lantern fire_bricks reinforced_fire_bricks fire_brick_shelf fireproof_door firebox minecraft:ladder minecraft:scaffolding minecraft:item_frame minecraft:glow_item_frame minecraft:painting minecraft:tinted_glass minecraft:note_block minecraft:jukebox barrel_rack");
        for(String w:WOODS) {
            for(String k:new String[]{"workbench","chest","trapped_chest","crate","barrel","scribing_table","sewing_table","loom","sluice","lectern","bookshelf","shelf","tool_rack","support","sign"}) e.add("wood/"+k+"/"+w);
            for(String m:METALS) e.add("wood/hanging_sign/"+m+"/"+w);
            for(String k:new String[]{"axle","bladed_axle","encased_axle","gear_box","clutch","water_wheel"}) e.add("wood/"+k+"/"+w);
        }
        e.add("ceramic/large_vessel"); for(String c:COLORS) e.add("ceramic/large_vessel/"+c); e.add("candle"); for(String c:COLORS) e.add("candle/"+c); for(String c:COLORS) e.add("minecraft:"+c+"_bed");
    }
    private static void stoneTools(Entries e,String kinds) { for(String category:new String[]{"igneous_intrusive","igneous_extrusive","sedimentary","metamorphic"}) for(String k:kinds.split(" ")) e.add("stone/"+k+"/"+category); }
    private static void tools(Entries e) {
        e.ids("basket ceramic/vessel wooden_bucket ceramic/jug silica_glass_bottle firestarter flint_and_pyrite minecraft:flint_and_steel"); stoneTools(e,"axe hammer hoe knife shovel"); e.ids("obsidian_axe obsidian_hammer obsidian_hoe obsidian_shovel obsidian_knife");
        for(String m:METALS) { if(m.equals("red_steel")||m.equals("blue_steel")) e.add("metal/bucket/"+m); for(String k:"tuyere pickaxe propick axe shovel hoe chisel hammer saw knife scythe fishing_rod shears".split(" ")) e.add("metal/"+k+"/"+m); }
        e.ids("blowpipe ceramic_blowpipe blowpipe_with_glass");
        for(String pipe:new String[]{"ceramic_blowpipe_with_glass","blowpipe_with_glass"}) for(String glass:new String[]{"silica","hematitic","olivine","volcanic"}) {
            Item p=item(pipe), batch=item(glass+"_glass_batch"); if(p!=null && batch!=null) { ItemStack stack=new ItemStack(p); stack.set(GlassOperations.TYPE,new GlassOperations(List.of(),new ItemStack(batch))); e.add(stack); }
        }
        e.ids("jacks gem_saw paddle wool_cloth bone_needle minecraft:writable_book minecraft:spyglass minecraft:map minecraft:clock minecraft:compass minecraft:lead minecraft:saddle rope steel_rope_anchor spindle jute_net handstone minecraft:bowl ceramic/bowl pan/empty");
        for(String w:WOODS) e.add("wood/boat/"+w); e.add("minecraft:minecart"); for(String w:WOODS) e.add("wood/chest_minecart/"+w); e.ids("minecraft:rail minecraft:powered_rail minecraft:detector_rail minecraft:activator_rail");
        for(String c:COLORS) e.add("ceramic/"+c+"_glazed_vessel"); e.ids("hematitic_glass_bottle olivine_glass_bottle volcanic_glass_bottle empty_jar empty_jar_with_lid jar_lid flower_cutting"); for(String fish:new String[]{"bluegill","burbot","crappie","lake_trout","largemouth_bass","rainbow_trout","smallmouth_bass","cod","jellyfish","tropical_fish","pufferfish"}) e.add("bucket/"+fish);
    }
    private static void combat(Entries e) {
        stoneTools(e,"axe javelin knife"); e.ids("obsidian_javelin obsidian_macuahuitl minecraft:leather_helmet minecraft:leather_chestplate minecraft:leather_leggings minecraft:leather_boots minecraft:shield minecraft:leather_horse_armor");
        for(String m:METALS) for(String k:"axe hammer knife javelin sword mace helmet chestplate greaves boots shield horse_armor".split(" ")) e.add("metal/"+k+"/"+m);
        e.ids("minecraft:gunpowder powderkeg minecraft:snowball minecraft:bow minecraft:crossbow minecraft:arrow glow_arrow");
    }
    private static void foods(Entries e) { e.ids("cake minecraft:sugar"); for(String food:FOODS) e.add("food/"+food); for(String type:new String[]{"dairy","fruit","grain","protein","vegetables"}) e.add("food/"+type+"_soup"); for(String type:new String[]{"dairy","fruit","grain","protein","vegetables"}) e.add("food/"+type+"_salad"); for(String fruit:FRUITS) { e.add("jar/"+fruit); e.add("jar/"+fruit+"_unsealed"); e.add(fruit+"_jam"); } e.ids("minecraft:water_bucket minecraft:milk_bucket bucket/beer bucket/cider bucket/rum bucket/sake bucket/vodka bucket/whiskey"); }
    private static void ingredients(Entries e) {
        e.ids("minecraft:charcoal minecraft:leather minecraft:gunpowder minecraft:clay_ball minecraft:clay soot sandpaper minecraft:paper minecraft:book minecraft:stick stick_bunch stick_bundle minecraft:flint groundcover/obsidian_shard minecraft:bone minecraft:bone_meal blank_disc brass_mechanisms burlap_cloth silk_cloth wool_cloth wool wool_yarn minecraft:string minecraft:feather minecraft:snowball minecraft:ink_sac minecraft:glow_ink_sac compost rotten_compost pure_nitrogen pure_potassium pure_phosphorus daub dirty_jute_net cactus_wood dried_cactus_wood aggregate fire_clay_block fire_clay kaolin_clay glue minecraft:slime_ball goat_horn alfalfa canola jute jute_fiber olive_paste canola_paste mortar papyrus papyrus_strip soaked_papyrus_strip unrefined_paper minecraft:bowl ceramic/bowl straw");
        e.prefix("powder/"); e.prefix("ore_powder/"); e.ids("blubber"); e.prefix("hide/"); e.ids("treated_hide alabaster_brick ceramic/unfired_brick minecraft:brick ceramic/unfired_fire_brick fire_brick ceramic/unfired_crucible ceramic/unfired_flower_pot ceramic/unfired_bowl ceramic/unfired_pan ceramic/unfired_spindle_head spindle_head ceramic/unfired_pot ceramic/unfired_vessel ceramic/unfired_large_vessel ceramic/unfired_jug");
        for(String c:COLORS) e.add("ceramic/"+c+"_unfired_vessel"); for(String c:COLORS) e.add("ceramic/unfired_large_vessel/"+c); e.prefix("ceramic/unfired_mold/"); e.prefix("ceramic/mold/"); e.ids("unfired_blowpipe silica_glass_batch hematitic_glass_batch olivine_glass_batch volcanic_glass_batch lamp_glass lens silica_glass_bottle hematitic_glass_bottle olivine_glass_bottle volcanic_glass_bottle empty_jar empty_jar_with_lid jar_lid");
        for(String w:WOODS) e.add("wood/lumber/"+w); for(String color:COLORS) e.add("minecraft:"+color+"_dye"); e.prefix("gem/"); stoneTools(e,"axe_head hoe_head hammer_head javelin_head shovel_head knife_head");
        for(String m:METALS) { e.add("bucket/metal/"+m); e.add("metal/anvil/"+m); if(m.equals("wrought_iron")) e.ids("raw_iron_bloom refined_iron_bloom"); for(String k:"ingot double_ingot sheet double_sheet rod unfinished_lamp pickaxe_head propick_head axe_head shovel_head hoe_head chisel_head hammer_head saw_blade knife_blade scythe_blade javelin_head sword_blade mace_head fish_hook unfinished_helmet unfinished_chestplate unfinished_greaves unfinished_boots".split(" ")) e.add("metal/"+k+"/"+m); }
        for(String soil:SOILS) {e.add("mud_brick/"+soil); e.add("drying_bricks/"+soil);} for(String rock:ROCKS) e.add("rock/brick/"+rock);
        for(String ore:GRADED) {e.add("ore/small_"+ore); for(String grade:new String[]{"poor","normal","rich"}) e.add("ore/"+grade+"_"+ore);} e.fluidBuckets();
    }
}
