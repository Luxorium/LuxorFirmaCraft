/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

/** A block entity that can receive air from a neighboring bellows. */
public interface BellowsConsumer
{
    default boolean canAcceptAir() { return true; }
    void intakeAir(int amount);
}
