package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ClientEntryFactsTest {
  @Test
  void public050MetadataRecordAndFactPatternsRemainUnchanged() {
    var original =
        new ClientEntryMetadata(
            List.of(
                new ClientEntryMetadata.Fact(
                    ClientEntryMetadata.Kind.APPLICABILITY,
                    Component.literal("An original caption"))));
    var extracted =
        switch (original) {
          case ClientEntryMetadata(var facts) ->
              switch (facts.getFirst()) {
                case ClientEntryMetadata.Fact(var kind, var text) ->
                    kind.name() + ":" + text.getString();
              };
        };
    assertEquals("APPLICABILITY:An original caption", extracted);
    assertEquals("Applies to: An original caption", original.caption().getString());
    var bridged = ClientEntryFacts.fromMetadata(original);
    assertEquals(ClientEntryFacts.Icon.NONE, bridged.facts().getFirst().icon());
    assertEquals(
        "An original caption",
        bridged.facts().getFirst().caption(ClientEntryFacts.Mode.QUIET_LABELS).getString());
  }

  @Test
  void quietAndLabeledUseTheSameFactsAndPreciseExplanation() {
    var help = Component.literal("This client changes; the server and other players do not.");
    var client = ClientEntryFacts.applicability(ClientEntryFacts.Applicability.CLIENT, help);
    assertEquals("Client", client.caption(ClientEntryFacts.Mode.QUIET_LABELS).getString());
    assertEquals(
        "Applies to: Client", client.caption(ClientEntryFacts.Mode.LABELED_FACTS).getString());
    assertEquals(ClientEntryFacts.Icon.CLIENT, client.icon());
    assertEquals("Applies to: Client\n" + help.getString(), client.explanation().getString());
    assertEquals("Applies to: Client", client.tooltip().getString());
    var restart =
        ClientEntryFacts.application(
            ClientEntryFacts.Application.MINECRAFT_RESTART,
            Component.literal("The saved choice is read next launch; this session is unchanged."));
    assertEquals(
        "Restart Minecraft", restart.caption(ClientEntryFacts.Mode.QUIET_LABELS).getString());
    assertEquals(
        "Takes effect: Restart Minecraft",
        restart.caption(ClientEntryFacts.Mode.LABELED_FACTS).getString());
  }

  @Test
  void everyRoutineFactHasSummaryOnlyTooltipWithoutDiscardingOwnerHelp() {
    var help = Component.literal("Supplemental owner details\nwith another paragraph.");
    var declared = new ArrayList<ClientEntryFacts.Fact>();
    for (var side : ClientEntryFacts.Applicability.values())
      declared.add(ClientEntryFacts.applicability(side, help));
    for (var timing : ClientEntryFacts.Application.values())
      declared.add(ClientEntryFacts.application(timing, help));
    declared.add(
        new ClientEntryFacts.Fact(
            ClientEntryMetadata.Kind.EDITING_CONTEXT, Component.literal("Future worlds"), help));
    for (var fact : declared) {
      assertFalse(fact.tooltip().getString().contains("\n"));
      assertFalse(fact.tooltip().getString().contains("Supplemental"));
      assertTrue(fact.explanation().getString().endsWith(help.getString()));
      assertEquals(help.getString(), fact.help().getString());
      var information = new ClientEntryFacts(List.of(fact)).informationFacts().getFirst();
      assertTrue(information.value().getString().endsWith(help.getString()));
    }
  }

  @Test
  void essentialNewWorldRestrictionAndUnknownRequirementsRemainVisibleInBothModes() {
    var newWorld =
        ClientEntryFacts.application(
            ClientEntryFacts.Application.NEW_WORLDS_ONLY,
            Component.literal("Existing world identity is unchanged."));
    for (var mode : ClientEntryFacts.Mode.values())
      assertTrue(newWorld.caption(mode).getString().contains("New worlds only"));
    assertNotEquals(
        newWorld.icon(),
        ClientEntryFacts.application(
                ClientEntryFacts.Application.MINECRAFT_RESTART, Component.empty())
            .icon());
    assertEquals(
        "Application requirement unknown",
        ClientEntryFacts.application(ClientEntryFacts.Application.UNKNOWN, Component.empty())
            .caption(ClientEntryFacts.Mode.QUIET_LABELS)
            .getString());
    assertEquals(
        "Application requirements vary",
        ClientEntryFacts.application(ClientEntryFacts.Application.MIXED, Component.empty())
            .caption(ClientEntryFacts.Mode.QUIET_LABELS)
            .getString());
  }

  @Test
  void inlineAndInformationKeepExactlyTheSameSavedAndRunningObservation() {
    var message = Component.literal("Saved Off; still running On. Restart Minecraft to finish.");
    var detail = Component.literal("Startup hooks remain installed until the next launch.");
    var status =
        new ClientEntryFacts.Status(ClientEntryFacts.State.PENDING_APPLICATION, message, detail);
    var facts =
        new ClientEntryFacts(
            List.of(
                ClientEntryFacts.application(
                    ClientEntryFacts.Application.MINECRAFT_RESTART, Component.empty())),
            Optional.of(status));
    assertFalse(status.failure());
    assertEquals(message.getString(), facts.status().orElseThrow().text().getString());
    assertEquals("Status", facts.informationFacts().getLast().label().getString());
    assertEquals(
        message.getString() + "\n" + detail.getString(),
        facts.informationFacts().getLast().value().getString());
    for (var state : ClientEntryFacts.State.values())
      assertEquals(
          state == ClientEntryFacts.State.FAILED,
          new ClientEntryFacts.Status(state, message, detail).failure());
  }

  @Test
  void factsAndStatusDefensivelyRetainOwnerComponents() {
    var title = Component.literal("Unavailable");
    var help = Component.literal("An optional provider is missing; requested On is retained.");
    var fact = new ClientEntryFacts.Fact(ClientEntryMetadata.Kind.APPLICABILITY, title, help);
    var status = new ClientEntryFacts.Status(ClientEntryFacts.State.UNAVAILABLE, title, help);
    var mutable = new ArrayList<>(List.of(fact));
    var facts = new ClientEntryFacts(mutable, Optional.of(status));
    title.append(" changed");
    help.append(" changed");
    mutable.clear();
    ((net.minecraft.network.chat.MutableComponent) fact.text()).append(" changed again");
    ((net.minecraft.network.chat.MutableComponent) fact.help()).append(" changed again");
    ((net.minecraft.network.chat.MutableComponent) status.text()).append(" changed again");
    ((net.minecraft.network.chat.MutableComponent) status.details()).append(" changed again");
    assertEquals("Unavailable", facts.facts().getFirst().text().getString());
    assertEquals("Unavailable", facts.status().orElseThrow().text().getString());
    assertEquals(
        "An optional provider is missing; requested On is retained.",
        facts.facts().getFirst().help().getString());
    assertThrows(UnsupportedOperationException.class, () -> facts.facts().clear());
    assertThrows(UnsupportedOperationException.class, () -> facts.informationFacts().clear());
  }

  @Test
  void invalidAndOversizedFactsRefuseWithoutAnOwnerOrSource() {
    var valid =
        new ClientEntryFacts.Fact(
            ClientEntryMetadata.Kind.APPLICABILITY, Component.literal("Client"), Component.empty());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ClientEntryFacts.Fact(
                ClientEntryMetadata.Kind.APPLICABILITY, Component.literal(" "), Component.empty()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ClientEntryFacts.Fact(
                ClientEntryMetadata.Kind.APPLICABILITY,
                Component.literal("x".repeat(1025)),
                Component.empty()));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ClientEntryFacts(java.util.Collections.nCopies(17, valid)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ClientEntryFacts.Status(
                ClientEntryFacts.State.FAILED, Component.empty(), Component.literal("cause")));
    var large = new ArrayList<ClientEntryFacts.Fact>();
    for (int i = 0; i < 9; i++)
      large.add(
          new ClientEntryFacts.Fact(
              ClientEntryMetadata.Kind.APPLICABILITY,
              Component.literal(i + "x".repeat(1023)),
              Component.literal("x".repeat(2048))));
    assertThrows(IllegalArgumentException.class, () -> new ClientEntryFacts(large));
    assertThrows(NullPointerException.class, () -> new ClientEntryFacts(null));
    assertThrows(NullPointerException.class, () -> new ClientEntryFacts(List.of(valid), null));
  }
}
