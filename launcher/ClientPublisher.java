import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

import static java.nio.file.StandardCopyOption.*;

/** Owner-only release publishing utility. It invokes the existing Git credential helper once,
 * then uploads a verified JAR and version manifest to a GitHub draft and publishes it.
 * No player, client or server runtime calls this tool. */
public final class ClientPublisher {
    record Latest(int version, String hash) {}
    record Draft(long id, String tag) {}

    interface Remote {
        Latest latest() throws Exception;
        default String assetUrl(int version, String fileName) { return fileName; }
        Draft prepare(int version, String hash) throws Exception;
        void upload(Draft draft, String name, Path file) throws Exception;
        String publish(Draft draft) throws Exception;
    }

    public static void main(String[] args) {
        try {
            Path folder = Path.of(".").toAbsolutePath().normalize();
            Properties settings = ClientUpdater.readLocal(folder.resolve("publisher.properties"));
            String repo = settings.getProperty("repository", "");
            String jar = settings.getProperty("jar", "client.jar");
            String git = settings.getProperty("git", "git");
            if (!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) throw new IOException("Set a valid GitHub repository in publisher.properties");
            if (!jar.matches("[A-Za-z0-9_.-]+\\.jar")) throw new IOException("Invalid local JAR filename");
            GitHub remote = new GitHub(repo, git);
            if (args.length == 1 && args[0].equals("--check")) {
                remote.checkAccess();
                System.out.println("GitHub publishing access verified for " + repo);
                return;
            }
            if (args.length != 0) throw new IOException("Usage: java -jar publisher.jar [--check]");
            run(folder, jar, remote);
        } catch (Exception e) {
            System.err.println("Client publication stopped: " + e.getMessage());
            System.exit(1);
        }
    }

    static void run(Path folder, String jarName, Remote remote) throws Exception {
        Path jar = folder.resolve(jarName);
        if (!Files.isRegularFile(jar)) throw new IOException("Put the new " + jarName + " in this folder first.");
        String hash = ClientUpdater.digest(jar);
        if (!ClientUpdater.valid(jar, hash)) throw new IOException("The new client is not a valid runnable JAR");
        Latest current = remote.latest();
        if (hash.equalsIgnoreCase(current.hash())) {
            Properties local = ClientUpdater.readLocal(folder.resolve("version.txt"));
            if (!Integer.toString(current.version()).equals(local.getProperty("version")) ||
                !hash.equalsIgnoreCase(local.getProperty("sha256", "")) || local.getProperty("jar", "").isBlank()) {
                Path temp = Files.createTempFile(folder, ".release-", ".txt");
                try {
                    writeManifest(temp, current.version(), remote.assetUrl(current.version(), jarName), hash);
                    Files.move(temp, folder.resolve("version.txt"), ATOMIC_MOVE, REPLACE_EXISTING);
                } finally { Files.deleteIfExists(temp); }
            }
            System.out.println("Client v" + current.version() + " is already published. No new release needed.");
            return;
        }
        int version = Math.addExact(current.version(), 1);
        Path manifest = Files.createTempFile(folder, ".release-", ".txt");
        try {
            System.out.println("Preparing client v" + version + "...");
            writeManifest(manifest, version, remote.assetUrl(version, jarName), hash);
            Draft draft = remote.prepare(version, hash);
            // Upload the binary first; the manifest and entire release become visible together.
            remote.upload(draft, jarName, jar);
            remote.upload(draft, "version.txt", manifest);
            // Do not publish if the input file changed while uploading.
            if (!ClientUpdater.digest(jar).equalsIgnoreCase(hash)) throw new IOException("The client JAR changed during publishing. Run again with the finished JAR.");
            String url = remote.publish(draft);
            Files.move(manifest, folder.resolve("version.txt"), ATOMIC_MOVE, REPLACE_EXISTING);
            System.out.println("Published client v" + version + ": " + url);
            System.out.println("Players receive it when they next open Play.bat.");
        } finally {
            Files.deleteIfExists(manifest);
        }
    }

    private static void writeManifest(Path path, int version, String jar, String hash) throws IOException {
        // Stable bytes let a retry verify an already-uploaded draft manifest.
        Files.writeString(path, "jar=" + jar + "\nsha256=" + hash + "\nversion=" + version + "\n", StandardCharsets.UTF_8);
    }

    static final class GitHub implements Remote {
        private final String repo;
        private final String git;
        private final String api;
        private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        private String token;
        private int version;

        GitHub(String repo, String git) {
            this.repo = repo;
            this.git = git;
            this.api = "https://api.github.com/repos/" + repo;
        }

        @Override public String assetUrl(int version, String fileName) {
            return "https://github.com/" + repo + "/releases/download/client-v" + version + "/" + fileName;
        }

        @Override public Latest latest() throws Exception {
            URI uri = URI.create("https://github.com/" + repo + "/releases/latest/download/version.txt");
            ClientUpdater.Release release = ClientUpdater.readRelease(uri);
            int number;
            try { number = Integer.parseInt(release.version()); }
            catch (NumberFormatException e) { throw new IOException("Latest version is not a whole number"); }
            if (number < 1) throw new IOException("Invalid release version");
            return new Latest(number, release.hash());
        }

        /** Reuses the owner's normal GitHub authentication without printing or saving credentials. */
        private String credential() throws Exception {
            if (token != null) return token;
            ProcessBuilder command = new ProcessBuilder(git, "-c", "credential.interactive=never", "credential", "fill");
            command.environment().put("GIT_TERMINAL_PROMPT", "0");
            command.environment().put("GCM_INTERACTIVE", "never");
            command.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process process = command.start();
            try (OutputStream out = process.getOutputStream()) {
                out.write(("protocol=https\nhost=github.com\npath=" + repo + ".git\n\n").getBytes(StandardCharsets.UTF_8));
            }
            String secret = null;
            try (BufferedReader in = process.inputReader(StandardCharsets.UTF_8)) {
                for (String line; (line = in.readLine()) != null;) {
                    if (line.startsWith("password=")) secret = line.substring(9);
                }
            }
            int status = process.waitFor();
            if (status != 0 || secret == null || secret.isBlank()) throw new IOException("GitHub credential is unavailable; sign in using your normal GitHub Git account.");
            token = secret;
            return token;
        }

        private Object request(String method, String url, String json, Path upload) throws Exception {
            URI uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || !Set.of("api.github.com", "uploads.github.com").contains(uri.getHost()) || uri.getUserInfo() != null)
                throw new IOException("Unexpected GitHub API endpoint");
            HttpRequest.Builder b = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMinutes(upload == null ? 1 : 4))
                .header("User-Agent", "native-client-publisher/1")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Authorization", "Bearer " + credential());
            if (upload != null) b.header("Content-Type", "application/octet-stream").method(method, HttpRequest.BodyPublishers.ofFile(upload));
            else if (json != null) b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
            else b.method(method, HttpRequest.BodyPublishers.noBody());
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() < 200 || r.statusCode() >= 300) throw new IOException("GitHub " + method + " returned HTTP " + r.statusCode());
            return new Json(r.body()).parse();
        }

        void checkAccess() throws Exception {
            Map<?, ?> r = object(request("GET", api, null, null));
            if (!Boolean.FALSE.equals(r.get("private")) || !Boolean.TRUE.equals(object(r.get("permissions")).get("push")))
                throw new IOException("The configured repository isn't public or cannot be published to.");
        }

        @Override public Draft prepare(int next, String hash) throws Exception {
            checkAccess();
            version = next;
            String tag = "client-v" + next;
            String marker = "client-publisher-sha256: " + hash;
            List<?> releases = list(request("GET", api + "/releases?per_page=100", null, null));
            for (Object entry : releases) {
                Map<?, ?> r = object(entry);
                if (!tag.equals(r.get("tag_name"))) continue;
                if (!Boolean.TRUE.equals(r.get("draft")) || !String.valueOf(r.get("body")).contains(marker))
                    throw new IOException("Release " + tag + " already exists with different content; nothing was overwritten.");
                System.out.println("Resuming matching draft " + tag);
                return new Draft(number(r.get("id")), tag);
            }
            String body = "{\"tag_name\":" + quote(tag) + ",\"name\":" + quote("Client v" + next) +
                ",\"body\":" + quote("Automatic client update.\n\n" + marker) + ",\"draft\":true,\"prerelease\":false}";
            Map<?, ?> r = object(request("POST", api + "/releases", body, null));
            if (!Boolean.TRUE.equals(r.get("draft")) || !tag.equals(r.get("tag_name"))) throw new IOException("GitHub did not create the expected draft");
            return new Draft(number(r.get("id")), tag);
        }

        @Override public void upload(Draft draft, String name, Path file) throws Exception {
            Map<?, ?> release = object(request("GET", api + "/releases/" + draft.id(), null, null));
            if (!Boolean.TRUE.equals(release.get("draft")) || !draft.tag().equals(release.get("tag_name"))) throw new IOException("Release is not the expected draft");
            String digest = "sha256:" + ClientUpdater.digest(file);
            for (Object item : list(release.get("assets"))) {
                Map<?, ?> asset = object(item);
                if (!name.equals(asset.get("name"))) continue;
                verifyAsset(asset, name, file, digest);
                System.out.println("Already uploaded " + name);
                return;
            }
            String upload = String.valueOf(release.get("upload_url")).split("\\{", 2)[0];
            if (!upload.equals("https://uploads.github.com/repos/" + repo + "/releases/" + draft.id() + "/assets"))
                throw new IOException("Unexpected release upload address");
            Map<?, ?> asset = object(request("POST", upload + "?name=" + URLEncoder.encode(name, StandardCharsets.UTF_8), null, file));
            verifyAsset(asset, name, file, digest);
            System.out.println("Uploaded and verified " + name);
        }

        private static void verifyAsset(Map<?, ?> asset, String name, Path file, String digest) throws IOException {
            if (!name.equals(asset.get("name")) || !"uploaded".equals(asset.get("state")) ||
                number(asset.get("size")) != Files.size(file) || !digest.equals(asset.get("digest")))
                throw new IOException("Draft asset " + name + " did not match the local file; refusing to publish.");
        }

        @Override public String publish(Draft draft) throws Exception {
            Map<?, ?> before = object(request("GET", api + "/releases/" + draft.id(), null, null));
            if (!Boolean.TRUE.equals(before.get("draft")) || !draft.tag().equals(before.get("tag_name")) ||
                list(before.get("assets")).size() != 2) throw new IOException("Expected two verified assets in the draft");
            Map<?, ?> release = object(request("PATCH", api + "/releases/" + draft.id(), "{\"draft\":false,\"prerelease\":false,\"make_latest\":\"true\"}", null));
            if (!Boolean.FALSE.equals(release.get("draft")) || !draft.tag().equals(release.get("tag_name"))) throw new IOException("Publication not confirmed");
            Map<?, ?> latest = object(request("GET", api + "/releases/latest", null, null));
            if (number(latest.get("id")) != draft.id()) throw new IOException("Release was published but is not yet marked latest; check GitHub before retrying.");
            return "https://github.com/" + repo + "/releases/tag/" + draft.tag();
        }
    }

    static Map<?, ?> object(Object o) throws IOException {
        if (o instanceof Map<?, ?> m) return m;
        throw new IOException("Unexpected GitHub JSON object");
    }
    static List<?> list(Object o) throws IOException {
        if (o instanceof List<?> l) return l;
        throw new IOException("Unexpected GitHub JSON array");
    }
    static long number(Object o) throws IOException {
        if (o instanceof Number n) return n.longValue();
        throw new IOException("Unexpected GitHub numeric value");
    }
    static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    /** Small JSON reader for GitHub's REST response; no JSON library required. */
    static final class Json {
        private final String s;
        private int p;
        Json(String s) { this.s = s; }
        Object parse() throws IOException {
            Object v = value();
            space();
            if (p != s.length()) throw bad();
            return v;
        }
        private void space() { while (p < s.length() && Character.isWhitespace(s.charAt(p))) p++; }
        private boolean take(char c) { space(); if (p < s.length() && s.charAt(p) == c) { p++; return true; } return false; }
        private IOException bad() { return new IOException("Invalid GitHub JSON response"); }
        private Object value() throws IOException {
            space(); if (p == s.length()) throw bad();
            char c = s.charAt(p);
            if (c == '{') {
                p++; Map<String,Object> m = new LinkedHashMap<>();
                if (take('}')) return m;
                do { String k = string(); if (!take(':')) throw bad(); m.put(k, value()); } while (take(','));
                if (!take('}')) throw bad();
                return m;
            }
            if (c == '[') {
                p++; List<Object> a = new ArrayList<>();
                if (take(']')) return a;
                do { a.add(value()); } while (take(','));
                if (!take(']')) throw bad();
                return a;
            }
            if (c == '"') return string();
            if (s.startsWith("true",p)) { p+=4; return true; }
            if (s.startsWith("false",p)) { p+=5; return false; }
            if (s.startsWith("null",p)) { p+=4; return null; }
            int start = p;
            while (p < s.length() && "-+0123456789.eE".indexOf(s.charAt(p)) >= 0) p++;
            if (start == p) throw bad();
            try { String n=s.substring(start,p); if(n.contains(".")||n.contains("e")||n.contains("E")) return Double.valueOf(n); return Long.valueOf(n); } catch (NumberFormatException e) { throw bad(); }
        }
        private String string() throws IOException {
            if(!take('"')) throw bad();
            StringBuilder out = new StringBuilder();
            while(p<s.length()) {
                char c=s.charAt(p++);
                if(c=='"') return out.toString();
                if(c!='\\') { out.append(c); continue; }
                if(p==s.length()) throw bad();
                char e=s.charAt(p++);
                switch(e) {
                    case '"','\\','/' -> out.append(e);
                    case 'n' -> out.append('\n'); case 'r' -> out.append('\r'); case 't' -> out.append('\t');
                    case 'b' -> out.append('\b'); case 'f' -> out.append('\f');
                    case 'u' -> { if(p+4>s.length()) throw bad(); try { out.append((char)Integer.parseInt(s.substring(p,p+4),16)); } catch(NumberFormatException ex){ throw bad(); } p+=4; }
                    default -> throw bad();
                }
            }
            throw bad();
        }
    }
}
