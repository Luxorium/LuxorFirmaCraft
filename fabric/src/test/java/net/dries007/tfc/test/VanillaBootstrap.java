/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.test;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;

public interface VanillaBootstrap
{
    @BeforeAll
    static void beforeAll()
    {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
}
