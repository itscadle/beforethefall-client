import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;

public final class ClientPublisherTest {
    private static int passed;
    private static void require(boolean b, String label) {
        if (!b) throw new AssertionError(label);
        passed++;
        System.out.println("PASS " + label);
    }
    private static void jar(Path p, int data) throws IOException {
        Manifest m = new Manifest();
        m.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        m.getMainAttributes().put(Attributes.Name.MAIN_CLASS, "Demo");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(p), m)) {
            out.putNextEntry(new JarEntry("data")); out.write(data); out.closeEntry();
        }
    }
    static final class Simulated implements ClientPublisher.Remote {
        int version = 1;
        String hash;
        boolean fail;
        int prepares;
        int publishes;
        String jarHash;
        String manifestHash;
        List<String> uploads = new ArrayList<>();
        Simulated(String hash) { this.hash = hash; }
        public ClientPublisher.Latest latest() { return new ClientPublisher.Latest(version, hash); }
        public ClientPublisher.Draft prepare(int next, String newHash) {
            if (next != version + 1) throw new AssertionError("wrong version");
            prepares++; jarHash = newHash;
            return new ClientPublisher.Draft(1, "client-v" + next);
        }
        public void upload(ClientPublisher.Draft d, String name, Path file) throws Exception {
            uploads.add(name);
            if (name.equals("version.txt")) {
                ClientUpdater.Release release = ClientUpdater.readRelease(file.toUri());
                if (!release.hash().equals(jarHash) || !release.version().equals(Integer.toString(version+1)))
                    throw new AssertionError("manifest mismatch");
                String h = ClientUpdater.digest(file);
                if (manifestHash != null && !manifestHash.equals(h)) throw new AssertionError("manifest differs on retry");
                manifestHash = h;
                if (fail) throw new IOException("simulated upload interruption");
            }
        }
        public String publish(ClientPublisher.Draft d) {
            if (!uploads.get(uploads.size()-1).equals("version.txt")) throw new AssertionError("manifest not last");
            publishes++; version++; hash = jarHash;
            manifestHash = null;
            return "https://example.invalid/releases/" + d.tag();
        }
    }
    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("publisher-test-");
        try {
            Path file = dir.resolve("client.jar");
            jar(file, 1);
            Simulated api = new Simulated(ClientUpdater.digest(file));
            ClientPublisher.run(dir, "client.jar", api);
            require(api.prepares == 0 && api.publishes == 0, "same JAR does not create a release");
            require(Files.exists(dir.resolve("version.txt")), "local version manifest reconciled");
            jar(file, 2);
            api.fail = true;
            boolean stopped = false;
            try { ClientPublisher.run(dir, "client.jar", api); } catch (IOException e) { stopped=true; }
            require(stopped && api.publishes == 0, "failed upload never publishes a partial release");
            require("1".equals(ClientUpdater.readLocal(dir.resolve("version.txt")).getProperty("version")), "failed upload preserves last local manifest");
            api.fail = false;
            ClientPublisher.run(dir, "client.jar", api);
            require(api.publishes == 1 && api.version == 2, "retry publishes exactly next version");
            require("2".equals(ClientUpdater.readLocal(dir.resolve("version.txt")).getProperty("version")), "local manifest updated after publication");
            require(api.hash.equals(ClientUpdater.digest(file)), "manifest and actual JAR hash match");
            ClientPublisher.run(dir, "client.jar", api);
            require(api.publishes == 1, "rerunning does not publish duplicates");
            require(new ClientPublisher.GitHub("owner/client", "git").assetUrl(2, "client.jar").equals("https://github.com/owner/client/releases/download/client-v2/client.jar"), "manifest pins the JAR to its exact release tag");
            Object parsed = new ClientPublisher.Json("{\"id\":504409252,\"assets\":[{\"name\":\"version.txt\",\"size\":155}],\"draft\":true}").parse();
            require(ClientPublisher.number(ClientPublisher.object(parsed).get("id")) == 504409252L, "native GitHub JSON decodes release IDs");
        } finally {
            try(var files = Files.walk(dir)) {
                for(Path p:files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
        System.out.println(passed + " checks passed");
    }
}
