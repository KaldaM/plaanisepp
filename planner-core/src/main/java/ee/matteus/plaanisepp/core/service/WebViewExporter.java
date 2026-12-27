package ee.matteus.plaanisepp.core.service;

import ee.matteus.plaanisepp.core.model.EventPlan;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import java.util.zip.*;

/** A ZIP with a self-contained index.html, plus a separately usable public JSON and map. */
public final class WebViewExporter {
    public void exportZip(EventPlan plan, WebViewMapper.Profile profile, byte[] mapPng,
                          int width, int height, Path target) throws IOException {
        WebView view = prepare(plan, profile, mapPng, width, height);
        Path absolute = target.toAbsolutePath();
        Path temp = Files.createTempFile(absolute.getParent(), ".web-export-", ".zip");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temp))) {
                entry(zip, "index.html", view.html().getBytes(StandardCharsets.UTF_8));
                entry(zip, "plan.json", view.json().getBytes(StandardCharsets.UTF_8));
                if (mapPng.length > 0) entry(zip, "map.png", mapPng);
            }
            Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }

    public WebView prepare(EventPlan plan, WebViewMapper.Profile profile, byte[] mapPng,
                           int width, int height) throws IOException {
        var mapper = new WebViewMapper();
        String json = mapper.toJson(mapper.map(plan, profile, width, height, mapPng.length > 0));
        return new WebView(json, createHtml(json, mapPng));
    }

    public record WebView(String json, String html) {}
    private static String createHtml(String json, byte[] mapPng) throws IOException {
        String template = readResource("/web-view/index.html", "Veebivaate mall puudub.");
        String client = readResource("/web-view/client.js", "Veebivaate klient puudub.");
        // JSON in an HTML script element must not be able to terminate that element.
        String escapedJson = json.replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026");
        return template.replace("__CLIENT_SCRIPT__", client)
                .replace("__MAP_DATA__", mapPng.length == 0 ? "" : "data:image/png;base64," + Base64.getEncoder().encodeToString(mapPng))
                .replace("__PLAN_DATA__", escapedJson);
    }

    private static String readResource(String path, String missingMessage) throws IOException {
        try (InputStream in = WebViewExporter.class.getResourceAsStream(path)) {
            if (in == null) throw new IOException(missingMessage);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void entry(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name)); zip.write(data); zip.closeEntry();
    }
}
