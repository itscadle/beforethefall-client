import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import java.util.jar.*;

public final class ClientUpdaterTest {
    private static int passed;
    private static void require(boolean result, String label) {
        if (!result) throw new AssertionError(label);
        passed++;
        System.out.println("PASS " + label);
    }
    private static void jar(Path path, int content) throws IOException {
        Manifest m = new Manifest();
        m.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        m.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "Demo");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(path), m)) {
            out.putNextEntry(new JarEntry("content"));
            out.write(content);
            out.closeEntry();
        }
    }
    private static void settings(Path dir, String address) throws IOException {
        Properties p = new Properties();
        p.setProperty("manifest", address);
        try (OutputStream o = Files.newOutputStream(dir.resolve("launcher.properties"))) { p.store(o, null); }
    }
    public static void main(String[] args) throws Exception {
        var latest = java.net.URI.create("https://github.com/owner/client/releases/latest/download/version.txt");
        var refreshed = ClientUpdater.refreshLatest(latest);
        require(refreshed.getPath().equals(latest.getPath()) && refreshed.getQuery().startsWith("client-update="), "latest GitHub URL gets a cache-busting query");
        var signed = java.net.URI.create("https://release-assets.githubusercontent.com/path?sig=example");
        require(ClientUpdater.refreshLatest(signed).equals(signed), "signed asset URL never changes");
        var other = java.net.URI.create("https://example.org/version.txt");
        require(ClientUpdater.refreshLatest(other).equals(other), "ordinary static host URL remains unchanged");
        Path fixture = Files.createTempDirectory("native-client-updater-test-");
        Path host = Files.createDirectory(fixture.resolve("host"));
        Path player = Files.createDirectory(fixture.resolve("player"));
        Path remote = host.resolve("client.jar"), published = host.resolve("version.txt");
        Path downloaded = player.resolve("client.jar"), record = player.resolve("installed.properties");
        try {
            jar(remote, 1);
            ClientUpdater.writeManifest("1", remote, "client.jar", published);
            settings(player, published.toUri().toString());
            ClientUpdater.update(player);
            require(ClientUpdater.digest(remote).equals(ClientUpdater.digest(downloaded)), "first launch downloads verified JAR");
            var timestamp = Files.getLastModifiedTime(downloaded);
            ClientUpdater.update(player);
            require(timestamp.equals(Files.getLastModifiedTime(downloaded)), "same version does not replace client");
            jar(remote, 2);
            ClientUpdater.writeManifest("2", remote, "client.jar", published);
            ClientUpdater.update(player);
            String lastHash = ClientUpdater.digest(downloaded);
            require(lastHash.equals(ClientUpdater.digest(remote)), "new release downloads on next launch");
            require("2".equals(ClientUpdater.readLocal(record).getProperty("version")), "installed version updates only after verification");
            jar(remote, 1);
            ClientUpdater.writeManifest("1", remote, "client.jar", published);
            ClientUpdater.update(player);
            require(lastHash.equals(ClientUpdater.digest(downloaded)), "stale older manifest must never downgrade the installed client");
            jar(remote, 3);
            ClientUpdater.writeManifest("3", remote, "client.jar", published);
            jar(remote, 4);
            ClientUpdater.update(player);
            require(lastHash.equals(ClientUpdater.digest(downloaded)), "bad checksum retains last verified JAR");
            settings(player, host.resolve("missing.txt").toUri().toString());
            ClientUpdater.update(player);
            require(lastHash.equals(ClientUpdater.digest(downloaded)), "offline update retains last verified JAR");
            settings(player, "http://example.invalid/version.txt");
            ClientUpdater.update(player);
            require(lastHash.equals(ClientUpdater.digest(downloaded)), "rejects insecure remote update URLs");
            Files.writeString(downloaded, "corrupt");
            boolean failed = false;
            try { ClientUpdater.update(player); } catch (IOException e) { failed = true; }
            require(failed, "refuses corrupt cached client");
            ClientUpdater.seed(remote, record);
            Files.copy(remote, downloaded, StandardCopyOption.REPLACE_EXISTING);
            settings(player, "");
            ClientUpdater.update(player);
            require(ClientUpdater.valid(downloaded, ClientUpdater.readLocal(record).getProperty("sha256")), "bundled client works with no update URL");
            try (var files = Files.list(player)) { require(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")), "temporary downloads cleaned up"); }
            System.out.println(passed + " checks passed");
        } finally {
            try (var files = Files.walk(fixture)) {
                for (Path p : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
}
