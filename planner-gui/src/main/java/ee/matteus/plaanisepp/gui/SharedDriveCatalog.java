package ee.matteus.plaanisepp.gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class SharedDriveCatalog {
    private final URI origin;
    private final ObjectMapper json = new ObjectMapper();

    SharedDriveCatalog(String address) {
        origin = URI.create(address);
        boolean loopback = "http".equals(origin.getScheme()) && "127.0.0.1".equals(origin.getHost());
        boolean https = "https".equals(origin.getScheme()) && origin.getHost() != null;
        if ((!loopback && !https) || origin.getRawUserInfo() != null || origin.getRawQuery() != null
                || origin.getRawFragment() != null || !List.of("", "/").contains(origin.getPath())) {
            throw new IllegalArgumentException("Kataloogi aadress peab olema HTTPS-aadress või kohalik http://127.0.0.1 aadress.");
        }
    }

    Listing festivals(String token) throws IOException, InterruptedException {
        return listing(token, "/v1/festivals");
    }

    List<PlanRef> activeBranches(String token, CloudPlanRevision source) throws IOException, InterruptedException {
        String planId = source.catalogPlanId();
        return planListing(token, planId).festivals().stream()
                .filter(festival -> festival.folderId().equals(source.festivalFolderId()))
                .flatMap(festival -> festival.plans().stream())
                .filter(plan -> plan.planId().equals(planId))
                .toList();
    }

    private Listing planListing(String token, String planId) throws IOException, InterruptedException {
        if (!validId(planId)) throw new IOException("Plaani ID ei ole korrektne.");
        return listing(token, "/v1/festivals?planId=" + planId);
    }

    void requireActiveEditor(String token, CloudPlanRevision source) throws IOException, InterruptedException {
        String planId = source.catalogPlanId();
        var festival = planListing(token, planId).festivals().stream()
                .filter(candidate -> candidate.folderId().equals(source.festivalFolderId()))
                .filter(candidate -> candidate.plans().stream().anyMatch(plan -> plan.planId().equals(planId)))
                .findFirst().orElseThrow(() -> new IOException(
                        "Selle kontoga pole plaan tiimi kataloogis nähtav. Vali plaani avanud konto."));
        if (!festival.editor()) {
            throw new IOException("Teise kontoga saatmiseks on vaja festivali toimetajaõigust.");
        }
        if (festival.plans().stream().noneMatch(plan -> plan.planId().equals(planId)
                && plan.fileId().equals(source.fileId()) && plan.sha256().equals(source.sourceSha256()))) {
            throw new IOException("Töökoopia alusversioon pole enam aktiivne. Ava tiimi plaan ja võrdle muudatusi enne saatmist.");
        }
    }

    private Listing listing(String token, String path) throws IOException, InterruptedException {
        JsonNode result = send(request(path, token).GET().build());
        if (!result.path("festivals").isArray()) {
            throw new IOException("Ühise kataloogi vastus ei ole korrektne.");
        }
        List<Festival> festivals = new ArrayList<>();
        for (JsonNode festival : result.path("festivals")) {
            String folder = id(festival, "driveFolderId");
            List<PlanRef> refs = new ArrayList<>();
            for (JsonNode plan : festival.path("plans")) {
                for (JsonNode revision : plan.path("revisions")) {
                    String digest = revision.path("sha256").asText();
                    if (!digest.matches("[0-9a-f]{64}")) {
                        throw new IOException("Kataloog tagastas vigase faili kontrollsumma.");
                    }
                    refs.add(new PlanRef(id(plan, "id"), plan.path("name").asText(), folder,
                            id(revision, "driveFileId"), digest, festival.path("serviceRead").asBoolean(),
                            "conflict".equals(plan.path("status").asText()), DriveRevisionDetails.fromCatalogue(revision)));
                }
            }
            festivals.add(new Festival(id(festival, "id"), festival.path("name").asText(), folder,
                    "editor".equals(festival.path("role").asText()), List.copyOf(refs)));
        }
        return new Listing(id(result, "subject"), List.copyOf(festivals));
    }

    List<Revision> history(String token, Festival festival, PlanRef plan)
            throws IOException, InterruptedException {
        JsonNode response = send(request("/v1/festivals/" + festival.id() + "/plans/" + plan.planId()
                + "/revisions", token).GET().build());
        if (!response.path("revisions").isArray()) {
            throw new IOException("Versiooniajaloo vastus ei ole korrektne.");
        }
        List<Revision> revisions = new ArrayList<>();
        for (JsonNode row : response.path("revisions")) {
            String digest = row.path("sha256").asText();
            if (!digest.matches("[0-9a-f]{64}")) {
                throw new IOException("Versiooniajalugu sisaldab vigast kontrollsummat.");
            }
            boolean head = row.path("head").asBoolean();
            var reference = new PlanRef(plan.planId(), plan.name(), festival.folderId(),
                    id(row, "driveFileId"), digest, plan.serviceRead(), row.path("conflict").asBoolean(),
                    DriveRevisionDetails.fromCatalogue(row));
            revisions.add(new Revision(reference, row.path("recordedAt").asText(""),
                    row.path("recordedBy").asText(""), head));
        }
        return List.copyOf(revisions);
    }

    void resolveConflict(String token, Festival festival, PlanRef chosen) throws IOException, InterruptedException {
        List<String> heads = festival.plans().stream().filter(plan -> plan.planId().equals(chosen.planId()))
                .map(PlanRef::fileId).distinct().toList();
        if (!festival.editor() || heads.size() < 2 || !heads.contains(chosen.fileId())) {
            throw new IOException("Aktiivse haru valimiseks on vaja avada konfliktne plaan toimetajana.");
        }
        String body = json.writeValueAsString(Map.of("chosenFileId", chosen.fileId(), "expectedHeads", heads));
        send(request("/v1/festivals/" + festival.id() + "/plans/" + chosen.planId() + "/resolve", token)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    void register(String token, Festival festival, String name, CloudPlanRevision source, DriveRevisionDetails details)
            throws IOException, InterruptedException {
        if (!festival.editor() || !festival.folderId().equals(source.festivalFolderId())) {
            throw new IOException("Plaan peab olema selle festivali Drive’i kaustas.");
        }
        String planId = source.catalogPlanId();
        if (!validId(planId) || !validId(festival.id())) {
            throw new IOException("Kataloogi plaani või festivali ID ei ole korrektne.");
        }
        String body = json.writeValueAsString(Map.of("name", name, "driveFolderId", source.festivalFolderId(),
                "driveFileId", source.fileId(), "sha256", source.sourceSha256(),
                "driveModifiedAt", details.modifiedAt(), "driveModifiedBy", details.modifiedBy()));
        send(request("/v1/festivals/" + festival.id() + "/plans/" + planId, token)
                .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    enum AppendResult { NOT_REGISTERED, UPDATED, CONFLICT }

    AppendResult appendIfRegistered(String token, Listing listing, LocalPlanWorkingCopyRepository.CatalogUpdate update)
            throws IOException, InterruptedException {
        var festival = listing.festivals().stream()
                .filter(candidate -> candidate.folderId().equals(update.folderId()))
                .filter(candidate -> candidate.plans().stream().anyMatch(plan -> plan.planId().equals(update.planId())))
                .findFirst();
        if (festival.isEmpty()) {
            return AppendResult.NOT_REGISTERED;
        }
        if (!festival.get().editor()) {
            throw new IOException("Konto saab festivali plaane vaadata, kuid vajab versiooni lisamiseks toimetajaõigust.");
        }
        String body = json.writeValueAsString(Map.of("driveFolderId", update.folderId(), "driveFileId", update.fileId(),
                "baseFileId", update.baseFileId(), "sha256", update.sha256(),
                "driveModifiedAt", update.details().modifiedAt(), "driveModifiedBy", update.details().modifiedBy()));
        var saved = send(request("/v1/festivals/" + festival.get().id() + "/plans/" + update.planId() + "/revisions", token)
                .header("Content-Type", "application/json").PUT(HttpRequest.BodyPublishers.ofString(body)).build());
        return saved.path("conflict").asBoolean() ? AppendResult.CONFLICT : AppendResult.UPDATED;
    }

    record Publication(String id, String festivalName, String planName, String publishedAt,
                       String publishedBy, String revokedAt, String revisionId, String updatedAt, String updatedBy) {
        boolean active() { return revokedAt.isBlank(); }
        boolean canUpdate() { return active() && validId(revisionId); }
    }

    List<Publication> publications(String token) throws IOException, InterruptedException {
        var rows = send(request("/v1/publications", token).GET().build()).path("publications");
        if (!rows.isArray()) throw new IOException("Veebivaadete loendit ei saanud lugeda.");
        var views = new ArrayList<Publication>();
        for (var row : rows) {
            if (!row.has("revokedAt") || !(row.get("revokedAt").isNull() || row.get("revokedAt").isTextual())) {
                throw new IOException("Veebivaate olek puudub.");
            }
            views.add(new Publication(id(row, "id"), row.path("festivalName").asText(),
                    row.path("planName").asText(), row.path("publishedAt").asText(),
                    row.path("publishedBy").asText(""), row.path("revokedAt").asText(""),
                    row.path("revisionId").asText(""), row.path("updatedAt").asText(""), row.path("updatedBy").asText("")));
        }
        return List.copyOf(views);
    }

    URI shareLink(Publication view) {
        return origin.resolve("/share/" + view.id());
    }

    void revokePublication(String token, Publication view) throws IOException, InterruptedException {
        if (!view.active() || !validId(view.id())) throw new IOException("Vali aktiivne veebivaade.");
        var result = send(request("/v1/publications/" + view.id() + "/revoke", token)
                .POST(HttpRequest.BodyPublishers.noBody()).build());
        if (!view.id().equals(id(result, "id"))) throw new IOException("Lingi sulgemise kinnitust ei saanud kontrollida.");
    }

    URI publishPermitView(String token, Festival festival, String planJson, byte[] png)
            throws IOException, InterruptedException {
        String path = "/v1/festivals/" + festival.id() + "/publications";
        var published = send(publicationRequest(path, token).POST(publicationBody(planJson, png)).build());
        return origin.resolve("/share/" + id(published, "id"));
    }

    URI updatePermitView(String token, Publication view, String planJson, byte[] png)
            throws IOException, InterruptedException {
        if (!view.canUpdate() || !validId(view.id())) throw new IOException("Vali loendist aktiivne veebivaade.");
        var result = send(publicationRequest("/v1/publications/" + view.id(), token)
                .header("If-Match", "\"" + view.revisionId() + "\"").PUT(publicationBody(planJson, png)).build());
        if (!view.id().equals(id(result, "id")) || view.revisionId().equals(id(result, "revisionId"))) {
            throw new IOException("Veebivaate uuendamise kinnitust ei saanud kontrollida.");
        }
        return shareLink(view);
    }

    private HttpRequest.Builder publicationRequest(String path, String token) {
        return request(path, token).timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json");
    }

    private HttpRequest.BodyPublisher publicationBody(String planJson, byte[] png) throws IOException {
        var body = json.createObjectNode();
        body.set("plan", json.readTree(planJson));
        body.put("mapPng", java.util.Base64.getEncoder().encodeToString(png));
        return HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body));
    }

    byte[] readRevision(String token, CloudPlanRevision source, boolean metadataOnly)
            throws IOException, InterruptedException {
        if (!validId(source.planId()) || !validId(source.fileId())) {
            throw new IOException("Valitud plaani või versiooni ID on vigane.");
        }
        String path = "/v1/plans/" + source.planId() + "/revisions/" + source.fileId() + "/content";
        var query = request(path, token).timeout(Duration.ofSeconds(60))
                .method(metadataOnly ? "HEAD" : "GET", HttpRequest.BodyPublishers.noBody()).build();
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()) {
            var response = client.send(query, HttpResponse.BodyHandlers.ofInputStream());
            try (var input = response.body()) {
                if (response.statusCode() != 200) {
                    if (response.statusCode() == 502 || response.statusCode() == 503) {
                        throw new DriveReadFailure(response.statusCode());
                    }
                    throw new IOException(switch (response.statusCode()) {
                        case 401 -> "Logi tiimi kataloogi uuesti sisse.";
                        case 404 -> "Sellel kontol pole valitud plaaniversioonile kataloogis ligipääsu.";
                        case 409 -> "Drive’i fail on muutunud või teisaldatud. Kontrolli plaani asukohta ja versiooni.";
                        case 413 -> "Drive’i faili suurus ei sobi importimiseks.";
                        default -> "Kataloog ei saanud Drive’i faili lugeda (HTTP " + response.statusCode() + ").";
                    });
                }
                if (!source.festivalFolderId().equals(response.headers().firstValue("X-Plan-Folder").orElse(""))
                        || !source.sourceSha256().equals(response.headers().firstValue("X-Plan-SHA256").orElse(""))) {
                    throw new IOException("Kataloogi vastus ei vasta valitud plaaniversioonile.");
                }
                if (metadataOnly) return new byte[0];
                byte[] bytes = input.readNBytes(GoogleDrivePlanImport.MAX_DOWNLOAD_BYTES + 1);
                if (bytes.length == 0 || bytes.length > GoogleDrivePlanImport.MAX_DOWNLOAD_BYTES) {
                    throw new IOException("Tiimi plaani suurus ei sobi importimiseks.");
                }
                return bytes;
            }
        }
    }

    private HttpRequest.Builder request(String path, String token) {
        return HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + token).header("User-Agent", "Plaanisepp-Desktop/1");
    }

    static final class DriveReadFailure extends IOException {
        DriveReadFailure(int status) {
            super(status == 503
                    ? "Tiimi kataloog ei saanud Drive’i lugemisluba. Kui viga kordub, palu halduril kontrollida teenusekonto ühendust."
                    : "Tiimi kataloog ei saanud faili Drive’ist lugeda. Ühendus võib olla ajutiselt katkenud. "
                    + "Kui viga kordub, palu halduril kontrollida, kas fail on ikka festivali kaustas "
                    + "ja teenusekontol on kausta vaatamisõigus.");
        }
    }

    static final class PublicationConflict extends IOException {
        PublicationConflict() {
            super("Veebivaade muutus vahepeal.");
        }
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                if (response.statusCode() == 409 && request.method().equals("PUT")
                        && request.uri().getPath().startsWith("/v1/publications/")) {
                    throw new PublicationConflict();
                }
                throw new IOException(switch (response.statusCode()) {
                    case 401 -> "Kataloogi sisselogimine aegus või klient ei ole lubatud.";
                    case 404 -> request.uri().getPath().startsWith("/v1/publications/")
                            ? "Veebivaade on suletud, puudub või kontol pole festivali toimetajaõigust."
                            : "Festivali ei leitud või kontol puudub muutmisõigus.";
                    case 413 -> "Veebivaate pakett on avaldamiseks liiga suur.";
                    case 428 -> "Veebivaate versioon puudub. Ava avaldatud veebivaated uuesti.";
                    case 409 -> request.uri().getPath().endsWith("/resolve")
                            ? "Konfliktiharud muutusid. Ava tiimi plaaniloend uuesti ja tee valik värske seisu põhjal."
                            : "Plaan on juba teise viitega registreeritud või festivalikaust ei klapi.";
                    default -> "Kataloogi päring ebaõnnestus (HTTP " + response.statusCode() + ").";
                });
            }
            return json.readTree(response.body());
        } catch (ConnectException exception) {
            throw new IOException("Tiimi kataloogiga ei saa ühendust aadressil " + origin
                    + ". Kontrolli, kas kataloogiteenus töötab.", exception);
        } catch (HttpTimeoutException exception) {
            throw new IOException("Tiimi kataloog ei vastanud aadressil " + origin + ".", exception);
        }
    }

    private static boolean validId(String value) {
        return value.matches("[A-Za-z0-9_-]{1,128}");
    }

    private static String id(JsonNode node, String field) throws IOException {
        String value = node.path(field).asText();
        if (!validId(value)) throw new IOException("Kataloog tagastas vigase ID.");
        return value;
    }

    record Listing(String subject, List<Festival> festivals) {}

    record Festival(String id, String name, String folderId, boolean editor, List<PlanRef> plans) {}

    record Revision(PlanRef reference, String recordedAt, String recordedBy, boolean head) {}

    record PlanRef(String planId, String name, String folderId, String fileId, String sha256,
                   boolean serviceRead, boolean conflict, DriveRevisionDetails details) {}
}
