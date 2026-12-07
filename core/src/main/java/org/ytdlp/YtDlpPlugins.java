package org.ytdlp;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Per-invocation extractor and output-naming plugins shared by previews and transfers. */
final class YtDlpPlugins implements AutoCloseable {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Path directory;
    private final Path configuration;

    private YtDlpPlugins(Path directory) {
        this.directory = directory;
        configuration = directory.resolve("names.json");
    }

    static YtDlpPlugins prepare() throws IOException {
        var plugins = new YtDlpPlugins(Files.createTempDirectory("odm-ytdlp-plugins-"));
        try {
            plugins.install("extractor", "odm_html5_embeds.py");
            return plugins;
        } catch (IOException | RuntimeException failure) {
            plugins.close();
            throw failure;
        }
    }

    private void install(String type, String filename) throws IOException {
        Path plugin = directory.resolve("odm/yt_dlp_plugins").resolve(type).resolve(filename);
        Files.createDirectories(plugin.getParent());
        try (var input = YtDlpPlugins.class.getResourceAsStream("/ytdlp/" + filename)) {
            if (input == null) { throw new IOException("Missing yt-dlp plugin " + filename); }
            Files.copy(input, plugin);
        }
    }

    void applyTo(List<String> command) {
        command.addAll(1, List.of("--plugin-dirs", directory.toString()));
    }

    void applyToDownload(List<String> command, YtDlpSettings settings, Path destination,
            boolean preserveExisting) throws IOException {
        install("postprocessor", "odm_output_name.py");
        updateOutputNames(settings, destination, preserveExisting);
        applyTo(command);
        command.addAll(1, List.of("--use-postprocessor",
                "OdmOutputName:when=pre_process;configuration=" + configuration));
    }

    void updateOutputNames(YtDlpSettings settings, Path destination, boolean preserveExisting) throws IOException {
        MAPPER.writeValue(configuration.toFile(), Map.of(
                "literal", settings.getOutputTemplate() == null ? "" : settings.getOutputTemplate(),
                "counter", settings.getOutputNameCounter(),
                "reserved", settings.getReservedOutputNames(),
                "preserve_existing", preserveExisting,
                "destination", destination == null ? "" : destination.toAbsolutePath().toString()));
    }

    @Override public void close() throws IOException {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
