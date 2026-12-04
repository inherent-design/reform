package design.inherent.reform.minecraft.client;

import design.inherent.reform.storage.OwnedFile;
import design.inherent.reform.storage.StorageBinding;
import java.io.IOException;
import java.nio.file.Path;

/** One bounded library-owned preference, using the existing checked local-file primitive. */
final class EntryFactsPreferenceFile {
  record Read(OwnedFile.Snapshot source, ClientEntryFacts.Mode mode) {}

  private final OwnedFile file;

  EntryFactsPreferenceFile(Path directory) {
    file = new OwnedFile(StorageBinding.relative(directory, "reform-client-presentation.txt"), 256);
  }

  Read read() throws IOException {
    var source = file.read();
    return new Read(
        source,
        source.text().isEmpty()
            ? ClientEntryFacts.Mode.QUIET_LABELS
            : decode(source.text().orElseThrow()));
  }

  OwnedFile.Result save(Read expected, ClientEntryFacts.Mode mode) {
    return file.write(expected.source(), encode(mode));
  }

  static String encode(ClientEntryFacts.Mode mode) {
    return "format=1\nfacts="
        + switch (java.util.Objects.requireNonNull(mode)) {
          case QUIET_LABELS -> "quiet_labels";
          case LABELED_FACTS -> "labeled_facts";
        }
        + "\n";
  }

  static ClientEntryFacts.Mode decode(String text) throws IOException {
    return switch (text) {
      case "format=1\nfacts=quiet_labels\n" -> ClientEntryFacts.Mode.QUIET_LABELS;
      case "format=1\nfacts=labeled_facts\n" -> ClientEntryFacts.Mode.LABELED_FACTS;
      default ->
          throw new IOException("Unknown presentation preference format; the file was retained");
    };
  }
}
