/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

/** Client player-time estimate between authoritative attachment updates. */
final class CalendarProjection
{
    private Object owner;
    private CalendarSystem.Snapshot source;
    private long playerTicks;

    synchronized CalendarSystem.Snapshot read(Object currentOwner, CalendarSystem.Snapshot current)
    {
        observe(currentOwner, current);
        return current == null ? null : new CalendarSystem.Snapshot(current.daysInMonth(), current.offset(), playerTicks, current.tfcCalendar());
    }

    synchronized void tick(Object currentOwner, CalendarSystem.Snapshot current, boolean running)
    {
        observe(currentOwner, current);
        if (current != null && running) playerTicks++;
    }

    synchronized long projectedTicks()
    {
        return source == null ? Long.MIN_VALUE : playerTicks;
    }

    synchronized void clear()
    {
        owner = null;
        source = null;
        playerTicks = 0;
    }

    private void observe(Object currentOwner, CalendarSystem.Snapshot current)
    {
        if (owner != currentOwner || source != current)
        {
            owner = currentOwner;
            source = current;
            playerTicks = current == null ? 0 : current.playerTicks();
        }
    }
}
