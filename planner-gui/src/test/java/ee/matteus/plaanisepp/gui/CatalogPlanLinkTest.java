package ee.matteus.plaanisepp.gui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogPlanLinkTest {
    @Test
    void acceptsOnlyFestivalAndPlanIdentifiers() {
        assertEquals(new CatalogPlanLink("festival-2026", "plan_1"),
                CatalogPlanLink.parse("plaanisepp://open/festival-2026/plan_1").orElseThrow());
        for (String invalid : List.of(
                "https://open/festival/plan",
                "plaanisepp://elsewhere/festival/plan",
                "plaanisepp://open@elsewhere/festival/plan",
                "plaanisepp://open/festival/plan?catalog=https://example.com",
                "plaanisepp://open/festival/plan#version",
                "plaanisepp://open/festival/plan/file",
                "plaanisepp://open/festival/%2e%2e",
                "plaanisepp://open/festival/" + "a".repeat(129))) {
            assertTrue(CatalogPlanLink.parse(invalid).isEmpty(), invalid);
        }
    }

    @Test
    void findsOnlyTheLinkedPlanInTheVisibleFestivalAndKeepsBothConflictBranches() {
        var left = plan("target", "left", true);
        var right = plan("target", "right", true);
        var festival = new SharedDriveCatalog.Festival("festival", "Festival", "folder", true,
                List.of(left, plan("other", "another-file", false), right));
        var listing = new SharedDriveCatalog.Listing("test-user", List.of(festival));

        assertEquals(List.of(left, right),
                new CatalogPlanLink("festival", "target").findPlan(listing).orElseThrow().plans());
        assertTrue(new CatalogPlanLink("other-festival", "target").findPlan(listing).isEmpty());
        assertTrue(new CatalogPlanLink("festival", "missing").findPlan(listing).isEmpty());
    }

    private static SharedDriveCatalog.PlanRef plan(String planId, String fileId, boolean conflict) {
        return new SharedDriveCatalog.PlanRef(planId, "Plaan", "folder", fileId, "a".repeat(64),
                false, conflict, DriveRevisionDetails.UNKNOWN);
    }
}
