package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ClientEntryMetadataTest {
  @Test
  void commonRequirementsAppearOnceWithoutMergingDifferentMeanings() {
    var requirement = fact(ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT, "Restart the game.");
    var different = fact(ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT, "Create a new world.");
    var metadata =
        new ClientEntryMetadata(
            List.of(
                fact(ClientEntryMetadata.Kind.APPLICABILITY, "Server behavior"),
                fact(ClientEntryMetadata.Kind.EDITING_CONTEXT, "Local installation defaults"),
                requirement,
                requirement,
                different));
    assertEquals(4, metadata.facts().size());
    assertEquals(
        "Applies to: Server behavior · Editing: Local installation defaults · "
            + "After saving: Restart the game. · After saving: Create a new world.",
        metadata.caption().getString());
  }

  @Test
  void declarationsAndReturnedCaptionsDoNotExposeMutableOwnerText() {
    var text = Component.literal("Client presentation");
    var fact = new ClientEntryMetadata.Fact(ClientEntryMetadata.Kind.APPLICABILITY, text);
    var facts = new ArrayList<>(List.of(fact));
    var metadata = new ClientEntryMetadata(facts);
    text.append(" changed");
    facts.clear();
    ((net.minecraft.network.chat.MutableComponent) fact.text()).append(" changed again");
    ((net.minecraft.network.chat.MutableComponent) metadata.caption()).append(" changed caption");
    assertEquals("Applies to: Client presentation", metadata.caption().getString());
    assertThrows(UnsupportedOperationException.class, () -> metadata.facts().clear());
  }

  @Test
  void existingConstructorAndArtworkModifiersRetainTheirContracts() {
    var old =
        new ClientEntryPresentation(Component.literal("Owner"), Optional.empty(), Optional.empty());
    assertEquals(ClientEntryMetadata.EMPTY, old.metadata());
    assertTrue(old.metadata().caption().getString().isEmpty());
    var metadata =
        new ClientEntryMetadata(
            List.of(fact(ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT, "Reopen the view.")));
    var changed = old.withMetadata(metadata).withEyebrow(Component.literal("New owner"));
    assertEquals(metadata, changed.metadata());
    assertEquals("Owner", old.eyebrow().getString());
    assertEquals("New owner", changed.eyebrow().getString());
  }

  @Test
  void invalidAndOversizedDeclarationsFailBeforeAnyOwnerIsEntered() {
    assertThrows(
        IllegalArgumentException.class, () -> fact(ClientEntryMetadata.Kind.APPLICABILITY, " "));
    assertThrows(
        IllegalArgumentException.class,
        () -> fact(ClientEntryMetadata.Kind.APPLICABILITY, "x".repeat(1025)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ClientEntryMetadata(
                java.util.Collections.nCopies(
                    17, fact(ClientEntryMetadata.Kind.APPLICABILITY, "Client"))));
    var tooMuch = new ArrayList<ClientEntryMetadata.Fact>();
    for (int i = 0; i < 9; i++)
      tooMuch.add(fact(ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT, i + "x".repeat(1023)));
    assertThrows(IllegalArgumentException.class, () -> new ClientEntryMetadata(tooMuch));
    assertThrows(NullPointerException.class, () -> new ClientEntryMetadata(null));
  }

  private static ClientEntryMetadata.Fact fact(ClientEntryMetadata.Kind kind, String value) {
    return new ClientEntryMetadata.Fact(kind, Component.literal(value));
  }
}
