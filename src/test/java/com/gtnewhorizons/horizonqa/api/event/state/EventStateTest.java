package com.gtnewhorizons.horizonqa.api.event.state;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EventStateTest {

    @Test
    public void maintenanceSnapshotTracksIssuesAndNamesFlags() {
        MaintenanceSnapshot prior = new MaintenanceSnapshot(MaintenanceSnapshot.WRENCH);
        MaintenanceSnapshot current = new MaintenanceSnapshot(
            MaintenanceSnapshot.WRENCH | MaintenanceSnapshot.CROWBAR | MaintenanceSnapshot.SOFT_MALLET);

        assertTrue(current.has(MaintenanceSnapshot.WRENCH));
        assertFalse(current.has(MaintenanceSnapshot.HARD_HAMMER));
        assertEquals(MaintenanceSnapshot.CROWBAR | MaintenanceSnapshot.SOFT_MALLET, current.newlySetSince(prior));
        assertEquals("WRENCH", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.WRENCH));
        assertEquals("SCREWDRIVER", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.SCREWDRIVER));
        assertEquals("SOFT_MALLET", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.SOFT_MALLET));
        assertEquals("HARD_HAMMER", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.HARD_HAMMER));
        assertEquals("SOLDERING_TOOL", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.SOLDERING_TOOL));
        assertEquals("CROWBAR", MaintenanceSnapshot.nameOf(MaintenanceSnapshot.CROWBAR));
        assertEquals("UNKNOWN(128)", MaintenanceSnapshot.nameOf(128));
        assertEquals(0, MaintenanceSnapshot.OK.mask());
    }

    @Test
    public void recipeIsActiveOnlyWithAPositiveDuration() {
        assertFalse(RecipeStateSnapshot.EMPTY.isActive());
        assertTrue(new RecipeStateSnapshot(true, 0, 1, 0L, 0, "", 0).isActive());
    }
}
