/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

/** Original decorative materials and their acquisition inputs used by chisel recipes. */
final class ChiselMaterials
{
    private ChiselMaterials() {}
    static void register()
    {
        Masonry.register();
        Candles.register();
        for (String rock : Stone.ROCKS)
        {
            String category=switch (rock) {
                case "granite" -> "felsic_igneous_intrusive";
                case "diorite" -> "intermediate_igneous_intrusive";
                case "gabbro" -> "mafic_igneous_intrusive";
                case "rhyolite" -> "felsic_igneous_extrusive";
                case "basalt" -> "mafic_igneous_extrusive";
                case "andesite", "dacite" -> "intermediate_igneous_extrusive";
                case "quartzite", "slate", "phyllite", "schist", "gneiss", "marble" -> "metamorphic";
                default -> "sedimentary";
            };
            var text=net.minecraft.network.chat.Component.translatable("tfc.enum.rockdisplaycategory."+category)
                .withStyle(net.minecraft.ChatFormatting.GRAY,net.minecraft.ChatFormatting.ITALIC);
            var lore=new net.minecraft.world.item.component.ItemLore(List.of(text));
            LFC.item("brick/"+rock, p -> new Item(p.component(net.minecraft.core.component.DataComponents.LORE,lore)));
        }
        LFC.block("smooth_mud_bricks", p -> new Block(mud(p)));
        LFC.item("daub", Item::new);
        for(String soil:Soils.VARIANTS)
        {
            String base="mud_bricks/"+soil;
            Block block=LFC.block(base,p->new Block(mud(p)));
            trims(base,block,ChiselMaterials::mudTrim);
            LFC.item("mud_brick/"+soil,Item::new);
            Block drying=LFC.block("drying_bricks/"+soil,p->new ChiselDryingBrick(p,soil));
            BerryTickCounter.support(drying);
        }
        String[] names={"brown","white","black","red","yellow","green","pink"};
        MapColor[] colors={MapColor.DIRT,MapColor.QUARTZ,MapColor.TERRACOTTA_BLACK,MapColor.TERRACOTTA_RED,MapColor.SAND,MapColor.COLOR_GREEN,MapColor.TERRACOTTA_PINK};
        for(int i=0;i<names.length;i++)
        {
            final MapColor color=colors[i];
            for(String kind:List.of("smooth","cut"))
            {
                String path=kind+"_sandstone/"+names[i];
                UnaryOperator<Properties> props=p->p.mapColor(color).strength(1.2f).requiresCorrectToolForDrops();
                Block base=LFC.block(path,p->new Block(props.apply(p)));
                trims(path,base,props);
            }
        }
        LFC.item("alabaster_brick",Item::new);
        for(String kind:List.of("raw","polished","bricks"))
            LFC.block("alabaster/"+kind,p->new Block(alabaster(p,MapColor.STONE,1.5f)));
        for(DyeColor dye:DyeColor.values())
        {
            MapColor color=mapColor(dye);
            String raw="alabaster/raw/"+dye.getName();
            LFC.block(raw,p->new Block(alabaster(p,color,1f)));
            for(String kind:List.of("polished","bricks"))
            {
                String path="alabaster/"+kind+"/"+dye.getName();
                UnaryOperator<Properties> props=p->alabaster(p,color,1.5f);
                Block base=LFC.block(path,p->new Block(props.apply(p)));
                trims(path,base,props);
            }
        }
    }
    private static Properties mud(Properties p)
    { return p.mapColor(MapColor.DIRT).sound(BlockSoundSets.MUD_BRICKS).instrument(NoteBlockInstrument.BASEDRUM).requiresCorrectToolForDrops().strength(2.6f); }
    private static Properties mudTrim(Properties p)
    { return p.mapColor(MapColor.DIRT).sound(BlockSoundSets.WART_BLOCK).strength(2.6f); }
    private static Properties alabaster(Properties p,MapColor color,float strength)
    { return p.mapColor(color).requiresCorrectToolForDrops().strength(strength,6f); }
    private static void trims(String path,Block base,UnaryOperator<Properties> props)
    {
        LFC.block(path+"_slab",p->new SlabBlock(props.apply(p)));
        LFC.block(path+"_stairs",p->new StairBlock(base.defaultBlockState(),props.apply(p)));
        LFC.block(path+"_wall",p->new WallBlock(props.apply(p)));
    }
    private static MapColor mapColor(DyeColor dye)
    {
        return switch(dye) {
            case WHITE -> MapColor.SNOW; case ORANGE -> MapColor.COLOR_ORANGE; case MAGENTA -> MapColor.COLOR_MAGENTA;
            case LIGHT_BLUE -> MapColor.COLOR_LIGHT_BLUE; case YELLOW -> MapColor.COLOR_YELLOW; case LIME -> MapColor.COLOR_LIGHT_GREEN;
            case PINK -> MapColor.COLOR_PINK; case GRAY -> MapColor.COLOR_GRAY; case LIGHT_GRAY -> MapColor.COLOR_LIGHT_GRAY;
            case CYAN -> MapColor.COLOR_CYAN; case PURPLE -> MapColor.COLOR_PURPLE; case BLUE -> MapColor.COLOR_BLUE;
            case BROWN -> MapColor.COLOR_BROWN; case GREEN -> MapColor.COLOR_GREEN; case RED -> MapColor.COLOR_RED; case BLACK -> MapColor.COLOR_BLACK;
        };
    }
}
