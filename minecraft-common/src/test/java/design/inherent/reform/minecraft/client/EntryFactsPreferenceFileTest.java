package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.storage.OwnedFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EntryFactsPreferenceFileTest {
  @TempDir Path directory;

  @Test
  void openingDoesNotCreateAFileAndExplicitChoiceSurvivesAFreshOwner() throws Exception {
    var owner = new EntryFactsPreferenceFile(directory);
    var read = owner.read();
    assertEquals(ClientEntryFacts.Mode.QUIET_LABELS, read.mode());
    try (var children = Files.list(directory)) {
      assertEquals(0, children.count());
    }
    assertEquals(
        OwnedFile.Persistence.SAVED, owner.save(read, ClientEntryFacts.Mode.LABELED_FACTS).state());
    assertEquals(
        ClientEntryFacts.Mode.LABELED_FACTS, new EntryFactsPreferenceFile(directory).read().mode());
  }

  @Test
  void anExternalEditIsRefusedWithoutReplacingItsBytes() throws Exception {
    var owner = new EntryFactsPreferenceFile(directory);
    var read = owner.read();
    var file = directory.resolve("reform-client-presentation.txt");
    Files.writeString(file, "external content\n");
    assertEquals(
        OwnedFile.Persistence.REFUSED,
        owner.save(read, ClientEntryFacts.Mode.LABELED_FACTS).state());
    assertEquals("external content\n", Files.readString(file));
    assertThrows(IOException.class, owner::read);
  }

  @Test
  void unknownVersionsDuplicateKeysOversizedAndLinkedFilesRemainUntouched() throws Exception {
    var owner = new EntryFactsPreferenceFile(directory);
    var file = directory.resolve("reform-client-presentation.txt");
    for (var invalid :
        new String[] {
          "format=2\nfacts=quiet_labels\n",
          "format=1\nfacts=quiet_labels\nfacts=labeled_facts\n",
          "x".repeat(257)
        }) {
      Files.writeString(file, invalid);
      assertThrows(IOException.class, owner::read);
      assertEquals(invalid, Files.readString(file));
    }
    Files.delete(file);
    var target = directory.resolve("other.txt");
    Files.writeString(target, EntryFactsPreferenceFile.encode(ClientEntryFacts.Mode.QUIET_LABELS));
    try {
      Files.createSymbolicLink(file, target);
    } catch (UnsupportedOperationException | IOException unsupported) {
      return;
    }
    assertThrows(IOException.class, owner::read);
    assertEquals(
        EntryFactsPreferenceFile.encode(ClientEntryFacts.Mode.QUIET_LABELS),
        Files.readString(target));
  }
}
