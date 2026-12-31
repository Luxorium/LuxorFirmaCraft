/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.rotation.Node;

interface MechanicalPart
{
    Node mechanicalNode();
    void mechanicalLoad();
    void mechanicalUnload();
}
