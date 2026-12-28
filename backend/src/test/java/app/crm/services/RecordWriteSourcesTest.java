package app.crm.services;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

// un record salvato fuori da RecordWriter salta validazione, blocchi, storico ed eventi, e nessuno se ne accorge
class RecordWriteSourcesTest {

    private static final Path SOURCES = Path.of("src/main/java");
    private static final Pattern REPOSITORY = Pattern.compile("\\bRecordRepository\\s+(\\w+)");

    private static boolean allowed(Path file) {
        String name = file.getFileName().toString();
        return List.of("RecordWriter.java", "RecordPurgeService.java").contains(name) || name.endsWith("Seeder.java");
    }

    static boolean writesRecords(String source) {
        String names = REPOSITORY.matcher(source).results().map(m -> m.group(1)).distinct().collect(Collectors.joining("|"));
        return !names.isEmpty() && Pattern.compile("\\b(" + names + ")\\s*(\\.|::)\\s*(save|delete)").matcher(source).find();
    }

    @Test
    void onlyTheWriterSavesRecords() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            List<Path> outside = files.filter(f -> f.toString().endsWith(".java") && !allowed(f)).filter(f -> {
                try {
                    return writesRecords(Files.readString(f));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).toList();
            assertThat(outside).as("usare RecordWriter").isEmpty();
        }
    }

    @Test
    void theCheckSeesEveryWayOfSaving() throws IOException {
        assertThat(writesRecords(Files.readString(SOURCES.resolve("app/crm/services/RecordWriter.java")))).isTrue();
        String field = "private final RecordRepository records; ";
        for (String call : List.of("records.save(r)", "records\n    .saveAll(all)", "records.saveAndFlush(r)", "records.deleteById(id)",
                "all.forEach(records::save)")) {
            assertThat(writesRecords(field + call)).as(call).isTrue();
        }
        assertThat(writesRecords(field + "records.findById(id); lines.save(line)")).isFalse();
    }
}
