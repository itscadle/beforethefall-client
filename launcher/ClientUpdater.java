import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import java.util.jar.JarFile;

import static java.nio.file.StandardCopyOption.*;

/** Optional, dependency-free launcher helper. Never starts, monitors, or stops a process. */
public final class ClientUpdater {
    private static final String CLIENT = "client.jar";
    private static final String SETTINGS = "launcher.properties";
    private static final String INSTALLED = "installed.properties";
    private static final long MAX_JAR = 128L * 1024 * 1024;
    private static final int MAX_MANIFEST = 16 * 1024;
    private static final HexFormat HEX = HexFormat.of();

    record Release(String version, String hash, URI uri) {}

    public static void main(String[] args) {
        try {
            if (args.length == 1 && args[0].equals("--check-java")) {
                System.exit(Runtime.version().feature() == 21 ? 0 : 1);
            }
            if (args.length == 1 && args[0].equals("update")) {
                update(Path.of(".").toAbsolutePath().normalize());
                return;
            }
            if (args.length == 5 && args[0].equals("manifest")) {
                writeManifest(args[1], Path.of(args[2]), args[3], Path.of(args[4]));
                return;
            }
            if (args.length == 3 && args[0].equals("seed")) {
                seed(Path.of(args[1]), Path.of(args[2]));
                return;
            }
            throw new IOException("Usage: update | manifest VERSION JAR URL OUTPUT | seed JAR INSTALLED");
        } catch (Exception e) {
            System.err.println("Client updater: " + e.getMessage());
            System.exit(1);
        }
    }

    static void update(Path root) throws IOException {
        Path client = root.resolve(CLIENT);
        Path installed = root.resolve(INSTALLED);
        Properties existing = readLocal(installed);
        String known = existing.getProperty("sha256", "");
        try {
            String address = readLocal(root.resolve(SETTINGS)).getProperty("manifest", "").trim();
            if (address.isEmpty()) throw new IOException("No update URL configured");
            URI manifest = URI.create(address);
            requireSource(manifest, true);
            Release release = readRelease(manifest);
            // A stale CDN response must never replace a verified newer numeric release.
            if (olderNumeric(release.version(), existing.getProperty("version", "")) && valid(client, known)) {
                System.out.println("Ignoring older release " + release.version() + "; keeping the latest verified installed client.");
                return;
            }
            if (!valid(client, release.hash())) {
                System.out.println("Downloading client " + release.version() + "...");
                Path temp = Files.createTempFile(root, ".client-", ".tmp");
                try {
                    try (InputStream in = open(release.uri(), manifest.getScheme().equalsIgnoreCase("file"));
                         OutputStream out = Files.newOutputStream(temp)) {
                        transfer(in, out, MAX_JAR);
                    }
                    if (!valid(temp, release.hash())) throw new IOException("Client SHA-256 or JAR validation failed");
                    Files.move(temp, client, ATOMIC_MOVE, REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temp);
                }
            }
            saveRecord(installed, release.version(), release.hash());
            System.out.println("Client " + release.version() + " ready.");
        } catch (Exception e) {
            if (!valid(client, known)) throw new IOException("No verified client available: " + e.getMessage(), e);
            System.out.println("Update unavailable (" + e.getMessage() + "); using the last verified client.");
        }
    }

    static boolean olderNumeric(String offered, String installed) {
        if (!offered.matches("[0-9]+") || !installed.matches("[0-9]+")) return false;
        return new java.math.BigInteger(offered).compareTo(new java.math.BigInteger(installed)) < 0;
    }

    static Properties readLocal(Path path) throws IOException {
        Properties p = new Properties();
        if (Files.exists(path)) {
            if (Files.size(path) > MAX_MANIFEST) throw new IOException("Settings file too large");
            try (InputStream in = Files.newInputStream(path)) { p.load(in); }
        }
        return p;
    }

    static Release readRelease(URI source) throws IOException {
        Properties p = new Properties();
        try (InputStream in = open(source, true); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            transfer(in, out, MAX_MANIFEST);
            p.load(new ByteArrayInputStream(out.toByteArray()));
        }
        String version = p.getProperty("version", "");
        String hash = p.getProperty("sha256", "");
        String jar = p.getProperty("jar", "");
        if (!version.matches("[A-Za-z0-9._-]{1,80}") || !hash.matches("[A-Fa-f0-9]{64}") || jar.isBlank())
            throw new IOException("Invalid version manifest");
        URI file = source.resolve(jar);
        requireSource(file, source.getScheme().equalsIgnoreCase("file"));
        return new Release(version, hash, file);
    }

    static void requireSource(URI source, boolean allowLocal) throws IOException {
        if ("https".equalsIgnoreCase(source.getScheme()) && source.getHost() != null && source.getUserInfo() == null) return;
        if (allowLocal && "file".equalsIgnoreCase(source.getScheme()) && source.getAuthority() == null) return;
        throw new IOException("Update URLs must use HTTPS (local file URLs allowed for testing)");
    }

    /** Avoid cached GitHub latest-release redirects, without modifying signed asset URLs. */
    static URI refreshLatest(URI source) {
        if ("https".equalsIgnoreCase(source.getScheme()) && "github.com".equalsIgnoreCase(source.getHost()) &&
            source.getPath().contains("/releases/latest/download/") && source.getRawQuery() == null) {
            return URI.create(source.toString() + "?client-update=" + System.currentTimeMillis());
        }
        return source;
    }

    static InputStream open(URI source, boolean allowLocal) throws IOException {
        requireSource(source, allowLocal);
        if ("file".equalsIgnoreCase(source.getScheme())) return Files.newInputStream(Path.of(source));
        URI uri = refreshLatest(source);
        for (int i = 0; i < 5; i++) {
            HttpURLConnection c = (HttpURLConnection) uri.toURL().openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(10000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0");
            c.setRequestProperty("Pragma", "no-cache");
            c.setRequestProperty("User-Agent", "634-client-updater/1");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = c.getHeaderField("Location");
                c.disconnect();
                if (location == null) throw new IOException("Missing redirect location");
                uri = uri.resolve(location);
                requireSource(uri, false);
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new IOException("HTTP " + code);
            }
            return new FilterInputStream(c.getInputStream()) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { c.disconnect(); }
                }
            };
        }
        throw new IOException("Too many redirects");
    }

    static void transfer(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        for (int n; (n = in.read(buffer)) != -1;) {
            total += n;
            if (total > limit) throw new IOException("Download too large");
            out.write(buffer, 0, n);
        }
    }

    static String digest(Path path) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) != -1;) md.update(buffer, 0, n);
            }
            return HEX.formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    static boolean valid(Path jar, String hash) {
        if (!hash.matches("[A-Fa-f0-9]{64}")) return false;
        try {
            if (!Files.isRegularFile(jar) || Files.size(jar) > MAX_JAR || !hash.equalsIgnoreCase(digest(jar))) return false;
            try (JarFile file = new JarFile(jar.toFile())) {
                return file.getManifest() != null && file.getManifest().getMainAttributes().getValue("Main-Class") != null;
            }
        } catch (IOException e) { return false; }
    }

    static void writeManifest(String version, Path jar, String url, Path output) throws IOException {
        if (!version.matches("[A-Za-z0-9._-]{1,80}") || url.isBlank() || url.contains("\n") || url.contains("\r"))
            throw new IOException("Invalid version or URL");
        String hash = digest(jar);
        if (!valid(jar, hash)) throw new IOException("Not a runnable client JAR");
        Properties p = new Properties();
        p.setProperty("version", version);
        p.setProperty("jar", url);
        p.setProperty("sha256", hash);
        try (OutputStream out = Files.newOutputStream(output)) { p.store(out, "Client release"); }
        System.out.println("Wrote " + output + " (" + version + ")");
    }

    static void seed(Path jar, Path installed) throws IOException {
        String hash = digest(jar);
        if (!valid(jar, hash)) throw new IOException("Not a runnable client JAR");
        saveRecord(installed, "bundled", hash);
    }

    static void saveRecord(Path installed, String version, String hash) throws IOException {
        Properties p = new Properties();
        p.setProperty("version", version);
        p.setProperty("sha256", hash);
        Path target = installed.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".version-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) { p.store(out, "Installed client"); }
            Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temp); }
    }
}
