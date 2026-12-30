# Optional client updater

The existing client JAR remains runnable exactly as before. The optional launcher is an ordinary Java 21 helper and a Windows batch entry point. It only downloads and verifies the game JAR, then the batch file runs the game normally. No services, application installation, process supervision, PID tracking, file locks or server-side integration.

## Build
From this folder with Java 21 on PATH:

```
javac -d out ClientUpdater.java
javac -cp out -d test-out ClientUpdaterTest.java
java -cp "out;test-out" ClientUpdaterTest
jar --create --file updater.jar --main-class ClientUpdater -C out .
```

For distribution, place `updater.jar`, `Play.bat` and `launcher.properties` together. Set `manifest` to the public HTTPS URL of your version file. An optional portable Java 21 runtime can live at `runtime/bin/java.exe`; the launcher only uses it if no installed Java 21 is available. No administrator rights are needed.

## Publishing an update

Build your ordinary client JAR. Generate its version file:

```
java -jar updater.jar manifest 1.1 client.jar client.jar version.txt
```

Upload or replace `client.jar` and then `version.txt` on your existing HTTPS static file host. The manifest contains the version, relative JAR URL, and SHA-256 of the actual compiled JAR. No update server is required. A public release asset URL can be used instead of a relative path. Only use a trusted HTTPS host you control: the checksum detects corrupt downloads, but is not an independent signature against compromise of the host.

Users click Play.bat; if there is a new verified JAR, it is swapped into place atomically. An offline or failed download uses the last verified client and does not overwrite it. A bundled initial client can be seeded using `java -jar updater.jar seed client.jar installed.properties`. The optional launcher never changes player cache, settings, or the server. Local file URLs are supported for offline development/testing; online update links must use HTTPS.

## Optional owner-only one-click publication

This tool is not part of the game JAR or player launcher. It uses the existing Git credential helper; it does not save passwords, alter source branches, or install background components. Compile from the launcher directory:

```
javac -d publisher-out ClientUpdater.java ClientPublisher.java
jar --create --file publisher.jar --main-class ClientPublisher -C publisher-out .
```

Copy `publisher.jar`, `publisher.properties`, and optionally `Update-Client.cmd` to the owner's release directory. Set the public GitHub repository and JAR name in `publisher.properties`. Run `java -jar publisher.jar --check` once to verify publishing access. Replace the client JAR and run `java -jar publisher.jar` (or double-click Update-Client.cmd). It compares against the public latest manifest, increments the version only if the JAR changed, uploads binary and manifest to a draft, verifies both hashes, then publishes as latest. An interrupted upload stays a draft; the same JAR can resume it. Existing releases and player ZIPs are not changed. This publishes a binary release; it does not push source commits.
