package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.Schema;
import design.inherent.reform.definition.SchemaHistory;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import java.util.Objects;

/** Pure source construction borrowed from the actual registration; no IO or owner declaration. */
public final class ClientSources {
  private static final JsonLimits JSON = new JsonLimits(262144, 64, 16384, 32768, 128, 4096);
  private final ClientRegistration registration;

  ClientSources(ClientRegistration registration) {
    this.registration = registration;
  }

  private <T> Schema<T> own(Schema<T> schema) {
    Objects.requireNonNull(schema);
    if (!registration.modId().equals(schema.id().namespace()))
      throw new IllegalArgumentException("A source must belong to its declaring mod namespace");
    return schema;
  }

  <T> JsonStore<T> newJson(Schema<T> schema) {
    own(schema);
    return new JsonStore<>(
        schema,
        new OwnedFile(
            StorageBinding.newJson(registration.configurationDirectory(), schema.id()),
            JSON.maximumBytes()),
        JsonStore.Format.NEW_ENVELOPE,
        JSON,
        DraftLimits.CONFIGURATION);
  }

  public <T> TextStore<T> existingJson(
      Schema<T> schema, JsonStore.Format format, String... relativeLocation) {
    return new JsonStore<>(
        own(schema), file(relativeLocation), format, JSON, DraftLimits.CONFIGURATION);
  }

  public <T> TextStore<T> properties(Schema<T> schema, String... relativeLocation) {
    return new PropertiesStore<>(
        own(schema), file(relativeLocation), JSON, DraftLimits.CONFIGURATION);
  }

  public <T> VersionedSource<T> versionedJson(
      SchemaHistory<T> history, String... relativeLocation) {
    Objects.requireNonNull(history);
    var store =
        relativeLocation.length == 0
            ? newJson(history.current())
            : existingJson(history.current(), JsonStore.Format.NEW_ENVELOPE, relativeLocation);
    return VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
  }

  private OwnedFile file(String... relativeLocation) {
    return new OwnedFile(
        StorageBinding.relative(registration.configurationDirectory(), relativeLocation),
        JSON.maximumBytes());
  }
}
