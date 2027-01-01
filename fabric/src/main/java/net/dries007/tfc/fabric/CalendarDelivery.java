/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Objects;
import java.util.function.Consumer;

final class CalendarDelivery
{
    static <T> void update(T previous, T next, boolean force, Runnable clear, Consumer<T> set)
    {
        if (Objects.equals(previous, next))
        {
            // Fabric only sends attachment changes when the new value differs.
            if (force && previous != null) { clear.run(); set.accept(next); }
        }
        else set.accept(next);
    }
    private CalendarDelivery() {}
}
