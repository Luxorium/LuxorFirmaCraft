/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

import java.util.Locale;
import com.google.common.base.CaseFormat;

public abstract class BaseConfig
{
    protected final String getConfigName(Enum<?> value, String suffix)
    {
        return CaseFormat.UPPER_UNDERSCORE.to(CaseFormat.LOWER_CAMEL, value.name()) + suffix;
    }

    protected final String getUserFriendlyName(Enum<?> value)
    {
        return value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
