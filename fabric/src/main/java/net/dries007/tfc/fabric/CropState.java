/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

final class CropState
{
    static final IntegerProperty[] AGES = new IntegerProperty[8];
    static { for (int i = 1; i < AGES.length; i++) AGES[i] = IntegerProperty.create("age", 0, i); }
    static final BooleanProperty MATURE = BooleanProperty.create("mature");
    static final BooleanProperty STICK = BooleanProperty.create("stick");
    static final EnumProperty<WildCropSeason.Part> PART = EnumProperty.create("part", WildCropSeason.Part.class);
    enum Fluid implements StringRepresentable { EMPTY, WATER; @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); } }
    static final EnumProperty<Fluid> FLUID = EnumProperty.create("fluid", Fluid.class);
}
