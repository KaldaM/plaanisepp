package ee.matteus.plaanisepp.gui;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

record DriveRevisionDetails(String modifiedAt, String modifiedBy) {
    static final DriveRevisionDetails UNKNOWN = new DriveRevisionDetails("", "");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    static DriveRevisionDetails fromDrive(JsonNode file) {
        return new DriveRevisionDetails(file.path("modifiedTime").asText(""),
                file.path("lastModifyingUser").path("displayName").asText(""));
    }

    static DriveRevisionDetails fromCatalogue(JsonNode revision) {
        return new DriveRevisionDetails(revision.path("driveModifiedAt").asText(""),
                revision.path("driveModifiedBy").asText(""));
    }

    String description() {
        String date = displayTime(modifiedAt);
        String time = date.isEmpty() ? "Muutmisaeg teadmata" : "Muudetud " + date;
        return time + (modifiedBy.isBlank() ? " · Muutja teadmata" : " · " + modifiedBy);
    }

    static String displayTime(String time) {
        try {
            return DATE.format(Instant.parse(time));
        } catch (DateTimeParseException ignored) {
            return "";
        }
    }
}
