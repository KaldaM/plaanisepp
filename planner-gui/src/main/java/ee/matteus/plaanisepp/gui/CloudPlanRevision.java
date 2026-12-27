package ee.matteus.plaanisepp.gui;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

/**
 * Provider-neutral identity of one immutable REV-1 plan revision.  Authentication
 * credentials deliberately do not belong to this value or the local registry.
 */
record CloudPlanRevision(
        String connectionId,
        String accountSub,
        String rootFolderId,
        String festivalFolderId,
        String fileId,
        String planId,
        String revisionId,
        String baseFileId,
        String sourceSha256,
        Instant lastConfirmedExchangeAt
) {
    CloudPlanRevision {
        requireIdentifier("connectionId", connectionId);
        requireIdentifier("accountSub", accountSub);
        requireIdentifier("rootFolderId", rootFolderId);
        requireIdentifier("festivalFolderId", festivalFolderId);
        requireIdentifier("fileId", fileId);
        requireIdentifier("planId", planId);
        requireIdentifier("revisionId", revisionId);
        if (baseFileId == null) {
            baseFileId = "";
        }
        if (sourceSha256 == null || !sourceSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Lähtefaili SHA-256 peab olema 64-kohaline väiketähtedes hex-räsi.");
        }
        if (lastConfirmedExchangeAt == null) {
            throw new IllegalArgumentException("Viimase kinnitatud vahetuse aeg puudub.");
        }
    }

    CloudPlanRevision forAccount(String account) {
        return new CloudPlanRevision(connectionId, account, rootFolderId, festivalFolderId, fileId,
                planId, revisionId, baseFileId, sourceSha256, lastConfirmedExchangeAt);
    }

    String catalogPlanId() {
        return planId.equals(fileId)
                ? UUID.nameUUIDFromBytes(("plaanisepp:drive:" + fileId).getBytes(StandardCharsets.UTF_8)).toString()
                : planId;
    }

    private static void requireIdentifier(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " puudub.");
        }
    }
}
