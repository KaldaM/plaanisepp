package ee.matteus.plaanisepp.gui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;

/** Only the refresh credential belongs in the OS vault. Secrets travel over pipes, never in arguments. */
interface GoogleSessionStore {
    String load() throws IOException, InterruptedException;
    void save(String value) throws IOException, InterruptedException;
    void clear() throws IOException, InterruptedException;

    static GoogleSessionStore system() {
        return new SystemGoogleSessionStore(ApplicationPreferences.open());
    }
}

final class SystemGoogleSessionStore implements GoogleSessionStore {
    private static final String RESOURCE = "ee.matteus.plaanisepp.google";
    private static final String SECRET_TOOL = "/usr/bin/secret-tool";

    // Preferences contain only a random entry name. Forget it even if the vault is locked
    // so an old login cannot come back after logout or a failed account switch.
    private static final String ENTRY = "googleSessionEntry";
    private final Preferences preferences;
    private String current;

    SystemGoogleSessionStore(Preferences preferences) {
        this.preferences = preferences;
        current = preferences.get(ENTRY, "");
    }

    @Override
    public String load() throws IOException, InterruptedException {
        return current.isEmpty() || !current.equals(preferences.get(ENTRY, "")) ? "" : run("lookup", current, "");
    }

    @Override
    public void save(String value) throws IOException, InterruptedException {
        clear();
        String key = UUID.randomUUID().toString();
        run("store", key, value);
        preferences.put(ENTRY, key);
        current = key;
    }

    @Override
    public void clear() throws IOException, InterruptedException {
        if (current.isEmpty()) return;
        String old = current;
        if (old.equals(preferences.get(ENTRY, ""))) preferences.remove(ENTRY);
        current = "";
        run("clear", old, "");
    }

    private String run(String action, String key, String input) throws IOException, InterruptedException {
        if (!key.matches("[a-f0-9-]{36}")) throw new IOException("Vigane turvahoidla kirje.");
        var process = command(action, key).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            try (var stdin = process.getOutputStream()) {
                stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(15, TimeUnit.SECONDS)) throw new IOException("Turvahoidla ei vastanud.");
            int code = process.exitValue();
            if (code == 1 && !action.equals("store")) return "";
            if (code != 0) throw new IOException("Turvahoidla pole kättesaadav.");
            try (var output = process.getInputStream()) {
                return new String(output.readAllBytes(), StandardCharsets.UTF_8).strip();
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private ProcessBuilder command(String action, String key) throws IOException {
        if (System.getProperty("os.name").startsWith("Windows")) {
            var shell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
            String script = """
                    $ErrorActionPreference = 'Stop'
                    $vault = [Windows.Security.Credentials.PasswordVault,Windows.Security.Credentials,ContentType=WindowsRuntime]::new()
                    $resource = '%s'
                    try { $item = $vault.Retrieve($resource, 'Google') }
                    catch { if ($_.Exception.GetBaseException().HResult -ne -2147023728) { exit 2 } }
                    """.formatted(RESOURCE + "." + key) + switch (action) {
                case "lookup" -> "if ($item) { $item.RetrievePassword(); [Console]::Write($item.Password) }";
                case "store" -> "$vault.Add([Windows.Security.Credentials.PasswordCredential,Windows.Security.Credentials,ContentType=WindowsRuntime]::new($resource,'Google',[Console]::In.ReadToEnd()))";
                case "clear" -> "if ($item) { $vault.Remove($item) }";
                default -> throw new IllegalArgumentException(action);
            };
            return new ProcessBuilder(shell.toString(), "-NoProfile", "-NonInteractive", "-Command", script);
        }
        if (!Files.isExecutable(Path.of(SECRET_TOOL))) throw new IOException("Turvahoidla pole kättesaadav.");
        return action.equals("store")
                ? new ProcessBuilder(SECRET_TOOL, action, "--label=Plaanisepp · Google", "application", RESOURCE, "session", key)
                : new ProcessBuilder(SECRET_TOOL, action, "application", RESOURCE, "session", key);
    }
}
