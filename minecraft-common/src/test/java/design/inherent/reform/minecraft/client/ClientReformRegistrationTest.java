package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Actual target model/registration checks. These do not claim a native setup or screen journey. */
class ClientReformRegistrationTest {
  @TempDir Path root;
  private static final AtomicInteger IDS = new AtomicInteger();

  public record Options(boolean enabled) {}

  private final class Registration implements ClientRegistration {
    private final String namespace = "facade" + IDS.incrementAndGet();
    final List<Runnable> setups = new ArrayList<>();
    int menuCount;

    public String modId() {
      return namespace;
    }

    public Path configurationDirectory() {
      return root;
    }

    public void onSetup(Runnable callback) {
      setups.add(callback);
    }

    public void registerMenu(Function<Screen, Screen> factory) {
      menuCount++;
    }

    public Subscription registerCommands(String literal, CommandTree tree) {
      throw new AssertionError("No command registration selected");
    }
  }

  private static Schema<Options> schema(String namespace, String path) {
    var enabled = FieldKey.of("enabled", ValueTypes.bool());
    var type =
        RecordType.<Options>builder(values -> new Options(values.get(enabled)))
            .field(enabled, Options::enabled)
            .build();
    return Schema.of(new DocumentId(namespace, path), 1, type, () -> new Options(true));
  }

  @Test
  void facadeAcquisitionAndSourceConstructionDoNotDeclareOwnersOrPerformIo() throws Exception {
    var registration = new Registration();
    var first = ClientReform.using(registration);
    var second = ClientReform.using(registration);
    var schema = schema(registration.modId(), "nested/preferences");
    var store =
        first
            .sources()
            .existingJson(schema, JsonStore.Format.EXISTING_BARE, "old", "preferences.json");
    assertEquals(root.resolve("old/preferences.json"), store.binding().path());
    assertSame(schema, store.schema());
    assertNotNull(second.sources().properties(schema, "old", "preferences.properties"));
    assertTrue(registration.setups.isEmpty());
    assertEquals(0, registration.menuCount);
    try (var files = Files.list(root)) {
      assertEquals(0, files.count());
    }
    assertThrows(
        IllegalArgumentException.class,
        () ->
            first
                .sources()
                .existingJson(schema, JsonStore.Format.EXISTING_BARE, "..", "escape.json"));
    assertThrows(
        IllegalArgumentException.class,
        () -> first.sources().properties(schema("foreign", "settings"), "foreign.properties"));
  }

  @Test
  void authoredMenuRegistersWithoutIoAndForeignSchemaRefusesBeforeRegistration() throws Exception {
    var registration = new Registration();
    var schema = schema(registration.modId(), "authored_menu");
    var preferences = ClientReform.using(registration).preferences(schema);
    var form =
        FormSpec.forSchema(schema)
            .title(net.minecraft.network.chat.Component.literal("Preferences"))
            .section(
                "general",
                net.minecraft.network.chat.Component.literal("General"),
                design.inherent.reform.minecraft.client.ui.FieldViews.toggle(
                    schema.field("enabled", Boolean.class)))
            .build();
    var foreign =
        FormSpec.forSchema(schema(registration.modId(), "authored_menu"))
            .title(net.minecraft.network.chat.Component.literal("Foreign"))
            .build();
    assertThrows(IllegalArgumentException.class, () -> preferences.registerMenu(foreign));
    assertEquals(0, registration.menuCount);
    preferences.registerMenu(form);
    assertEquals(1, registration.menuCount);
    assertEquals(ClientFileSettings.Lifecycle.REGISTERED, preferences.status().lifecycle());
    try (var files = Files.list(root)) {
      assertEquals(0, files.count());
    }
  }

  @Test
  void ordinaryDeclarationRetainsOneExactSchemaAndRefusesDuplicateOwners() throws Exception {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var schema = schema(registration.modId(), "settings");
    var handle = client.preferences(schema);
    assertSame(schema, handle.schema());
    assertEquals(1, registration.setups.size());
    assertEquals(ClientFileSettings.Lifecycle.REGISTERED, handle.status().lifecycle());
    assertFalse(handle.status().canRetryInitialization());
    assertTrue(handle.status().lastReceipt().isEmpty());
    assertEquals(SettingsHandle.Availability.UNINITIALIZED, handle.active().availability());
    assertTrue(handle.active().value().isEmpty());
    assertTrue(handle.active().effectiveRevision().isEmpty());
    assertFalse(handle.initialization().toCompletableFuture().isDone());
    assertSame(handle.initialization(), handle.initialization());
    var callerFuture = handle.initialization().toCompletableFuture();
    assertTrue(callerFuture.complete(null));
    assertFalse(handle.initialization().toCompletableFuture().isDone());
    assertThrows(
        IllegalArgumentException.class, () -> ClientReform.using(registration).preferences(schema));
    assertThrows(
        IllegalArgumentException.class,
        () -> client.preferences(schema(registration.modId(), "settings")));
    assertEquals(1, registration.setups.size());
    assertFalse(Files.exists(root.resolve(registration.modId())));
    assertEquals(0, registration.menuCount);
  }

  @Test
  void fixedRolesCannotBeDowncastIntoAnotherPublicationPolicy() {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var stagedSchema = schema(registration.modId(), "staged");
    var stagedStore =
        client.sources().existingJson(stagedSchema, JsonStore.Format.EXISTING_BARE, "staged.json");
    var staged =
        client.stagedSettings(
            stagedStore,
            FileOwner.Initialization.DEFER_MISSING,
            ApplicationEffects.root(
                ApplicationEffects.Timing.OWNER_MANAGED, "Applied by the declared owner."));
    var defaults = client.worldDefaults(schema(registration.modId(), "defaults"));
    var startupSchema = schema(registration.modId(), "startup");
    var startup =
        client.startupChoices(
            client.sources().properties(startupSchema, "startup.properties"), Optional.empty());
    assertFalse(staged instanceof ClientPreferences<?>);
    assertFalse(defaults instanceof ClientPreferences<?>);
    assertFalse(startup instanceof ClientPreferences<?>);
    assertFalse(staged instanceof WorldDefaults<?>);
    assertThrows(
        ClassCastException.class,
        () -> {
          var ignored = (ClientPreferences<?>) (Object) staged;
        });
    assertTrue(staged.saved().value().isEmpty());
    assertTrue(defaults.savedDefaults().value().isEmpty());
    assertTrue(startup.selectedAtStartup().value().isEmpty());
    assertTrue(startup.selectedAtStartup().effectiveRevision().isEmpty());
    assertEquals(3, registration.setups.size());
  }

  @Test
  void foreignBootstrapCandidateAndUndeclaredStagedEffectsRefuseBeforeRegistration() {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var exact = schema(registration.modId(), "startup");
    var equal = schema(registration.modId(), "startup");
    var candidate =
        DraftTree.from(equal.type(), equal.defaults(), DraftLimits.CONFIGURATION)
            .inspect(equal, new JsonLimits(4096, 16, 64, 128, 32, 32))
            .candidate()
            .orElseThrow();
    var store = client.sources().properties(exact, "startup.properties");
    assertThrows(
        IllegalArgumentException.class, () -> client.startupChoices(store, Optional.of(candidate)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            client.stagedSettings(
                store, FileOwner.Initialization.DEFER_MISSING, ApplicationEffects.UNDECLARED));
    assertTrue(registration.setups.isEmpty());
  }

  @Test
  void versionedSourceHelperRetainsDefaultLocationAndDoesNotStartMigration() throws Exception {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var current = schema(registration.modId(), "settings");
    var history =
        SchemaHistory.current(current, new DocumentId(registration.modId(), "history"), 1).build();
    var source = client.sources().versionedJson(history);
    assertEquals(
        root.resolve(registration.modId()).resolve("settings.json"), source.binding().path());
    assertEquals(
        SourceSchemaState.CURRENT,
        source.classify("{\"schemaVersion\":1,\"values\":{\"enabled\":false}}").state());
    assertEquals(SourceSchemaState.INVALID, source.classify("{\"enabled\":false}").state());
    assertTrue(registration.setups.isEmpty());
    assertFalse(Files.exists(root.resolve(registration.modId())));
  }

  @Test
  void versionedFacetsRetainFixedRolesAndConstructionHasNoEffects() throws Exception {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    java.util.function.Function<String, SchemaHistory<Options>> history =
        path -> {
          var current = schema(registration.modId(), path);
          return SchemaHistory.current(
                  current, new DocumentId(registration.modId(), path + "-history"), 1)
              .build();
        };
    var reviewed = MigrationOptions.reviewed();
    var preferences = client.preferences(history.apply("versioned-preferences"), reviewed);
    var defaults = client.worldDefaults(history.apply("versioned-defaults"), reviewed);
    var startup =
        client.startupChoices(
            client.sources().versionedJson(history.apply("versioned-startup")),
            Optional.empty(),
            reviewed);
    var staged =
        client.stagedSettings(
            client.sources().versionedJson(history.apply("versioned-staged")),
            FileOwner.Initialization.DEFER_MISSING,
            ApplicationEffects.root(
                ApplicationEffects.Timing.EXPLICIT_RELOAD, "Applied by its original owner."),
            reviewed);
    var callbackCount = new AtomicInteger();
    var live =
        client.preferences(
            client.sources().versionedJson(history.apply("versioned-live")),
            reviewed,
            ApplicationEffects.OWNER_PUBLICATION,
            new LiveApplication<>(value -> false, value -> callbackCount.incrementAndGet()));
    var metadata =
        client.preferences(
            client.sources().versionedJson(history.apply("versioned-metadata")),
            reviewed,
            ApplicationEffects.root(
                ApplicationEffects.Timing.REOPEN_VIEW, "Consumed when this view reopens."));
    for (var facet : List.of(preferences, defaults, startup, staged, live, metadata)) {
      assertEquals(ClientFileSettings.Lifecycle.REGISTERED, facet.status().lifecycle());
      assertTrue(facet.migrations().isEmpty());
      assertTrue(facet.status().migration().isEmpty());
      assertFalse(facet.initialization().toCompletableFuture().isDone());
    }
    assertFalse(defaults instanceof ClientPreferences<?>);
    assertFalse(staged instanceof ClientPreferences<?>);
    assertFalse(startup instanceof ClientPreferences<?>);
    assertTrue(startup.selectedAtStartup().value().isEmpty());
    assertEquals(0, callbackCount.get());
    assertEquals(6, registration.setups.size());
    try (var files = Files.list(root)) {
      assertEquals(0, files.count());
    }
  }

  @Test
  void versionedRegistrationCannotBypassDuplicateOwnerPathOrBootstrapChecks() {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var current = schema(registration.modId(), "owned");
    var history =
        SchemaHistory.current(current, new DocumentId(registration.modId(), "history"), 1).build();
    var source = client.sources().versionedJson(history, "owned.json");
    client.preferences(source, MigrationOptions.reviewed());
    assertThrows(
        IllegalArgumentException.class,
        () -> client.preferences(source, MigrationOptions.automatic()));
    var other = schema(registration.modId(), "other");
    var otherHistory =
        SchemaHistory.current(other, new DocumentId(registration.modId(), "other-history"), 1)
            .build();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            client.worldDefaults(
                client.sources().versionedJson(otherHistory, "owned.json"),
                FileOwner.Initialization.CREATE_DEFAULTS,
                MigrationOptions.reviewed()));
    var foreign =
        DraftTree.from(other.type(), other.defaults(), DraftLimits.CONFIGURATION)
            .inspect(other, new JsonLimits(4096, 16, 64, 128, 32, 32))
            .candidate()
            .orElseThrow();
    assertThrows(
        IllegalArgumentException.class,
        () -> client.startupChoices(source, Optional.of(foreign), MigrationOptions.reviewed()));
    assertEquals(1, registration.setups.size());
  }

  @Test
  void unavailableRecoveryBodySurvivesAuthoredFormAliasesWithoutOpeningAnotherOwner()
      throws Exception {
    var registration = new Registration();
    var client = ClientReform.using(registration);
    var current = schema(registration.modId(), "recoverable");
    var history =
        SchemaHistory.current(current, new DocumentId(registration.modId(), "history"), 1).build();
    var settings = client.preferences(history, MigrationOptions.reviewed());
    var form = settings.form(net.minecraft.network.chat.Component.literal("Settings"));
    var alias =
        form.atRoute(new DocumentId(registration.modId(), "alternate"))
            .withEntryMetadata(Map.of())
            .withEntryFacts(Map.of());
    assertEquals(form.document(), alias.document());
    var body = alias.recoveryBody().orElseThrow();
    var before = body.stamp();
    assertEquals(before, body.stamp());
    body.close();
    body.close();
    assertEquals(1, registration.setups.size());
    assertEquals(ClientFileSettings.Lifecycle.REGISTERED, settings.status().lifecycle());
    assertFalse(settings.initialization().toCompletableFuture().isDone());
    try (var files = Files.list(root)) {
      assertEquals(0, files.count());
    }
  }
}
