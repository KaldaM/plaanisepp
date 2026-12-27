package ee.matteus.plaanisepp.gui;

import java.util.Optional;
import java.util.regex.Pattern;

record CatalogPlanLink(String festivalId, String planId) {
    private static final String SCHEME = "plaanisepp:";
    private static final Pattern LINK = Pattern.compile(
            "(?i:plaanisepp)://open/([A-Za-z0-9_-]{1,128})/([A-Za-z0-9_-]{1,128})");

    static boolean hasScheme(String argument) {
        return argument.regionMatches(true, 0, SCHEME, 0, SCHEME.length());
    }

    static Optional<CatalogPlanLink> parse(String argument) {
        var match = LINK.matcher(argument);
        return match.matches() ? Optional.of(new CatalogPlanLink(match.group(1), match.group(2))) : Optional.empty();
    }

    Optional<SharedDriveCatalog.Festival> findPlan(SharedDriveCatalog.Listing listing) {
        return listing.festivals().stream()
                .filter(festival -> festival.id().equals(festivalId))
                .findFirst()
                .flatMap(festival -> {
                    var revisions = festival.plans().stream().filter(plan -> plan.planId().equals(planId)).toList();
                    return revisions.isEmpty() ? Optional.empty() : Optional.of(new SharedDriveCatalog.Festival(
                            festival.id(), festival.name(), festival.folderId(), festival.editor(), revisions));
                });
    }
}
