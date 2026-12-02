package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ClientEntryMetadataTest {
  @Test
  void public041EntryRecordPatternRemainsSourceCompatible() {
    var entry =
        new ClientEntryPresentation(
            Component.literal("Original"), Optional.empty(), Optional.empty());
    var caption =
        switch (entry) {
          case ClientEntryPresentation(var eyebrow, var leading, var background) ->
              eyebrow.getString();
        };
    assertEquals("Original", caption);
  }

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
  void originalFormsAndAliasesRetainTheirIdentityWithoutEnteringTheirSource() {
    var old =
        new ClientEntryPresentation(Component.literal("Owner"), Optional.empty(), Optional.empty());
    assertEquals("Owner", old.eyebrow().getString());
    var metadata =
        new ClientEntryMetadata(
            List.of(fact(ClientEntryMetadata.Kind.APPLICATION_REQUIREMENT, "Reopen the view.")));
    var path = design.inherent.reform.definition.FieldPath.ROOT.field("value");
    var id = design.inherent.reform.definition.DocumentId.parse("test:owner");
    var form =
        ClientForm.of(
            id,
            Component.literal("Owner"),
            () -> {
              throw new AssertionError("Metadata must not inspect the source");
            },
            parent -> {
              throw new AssertionError("Metadata must not open an editor");
            },
            Optional.empty());
    var decorated = form.withEntryMetadata(java.util.Map.of(path, metadata));
    var route = design.inherent.reform.definition.DocumentId.parse("test:alias");
    var alias = decorated.atRoute(route);
    assertTrue(form.entryMetadata().isEmpty());
    assertEquals(java.util.Map.of(path, metadata), decorated.entryMetadata());
    assertEquals(decorated.entryMetadata(), alias.entryMetadata());
    assertEquals(id, alias.document());
    assertEquals(route, alias.route());
    assertThrows(UnsupportedOperationException.class, () -> alias.entryMetadata().clear());
    assertThrows(
        IllegalArgumentException.class,
        () -> decorated.withEntryMetadata(java.util.Map.of(path, metadata)));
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
