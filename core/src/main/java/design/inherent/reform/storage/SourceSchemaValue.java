package design.inherent.reform.storage;

import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.SourcePath;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * A format's version and value selection. Synthetic representations do not carry original offsets.
 */
public record SourceSchemaValue(
    OptionalInt schemaVersion, JsonInput.Parsed parsed, SourcePath values) {
  public SourceSchemaValue {
    Objects.requireNonNull(schemaVersion);
    Objects.requireNonNull(parsed);
    Objects.requireNonNull(values);
    if (schemaVersion.isPresent() && schemaVersion.getAsInt() < 1)
      throw new IllegalArgumentException("Recognized source versions must be positive");
    var selected = parsed.copyTree();
    for (var segment : values.segments()) {
      if (segment instanceof SourcePath.Property property
          && selected.isJsonObject()
          && selected.getAsJsonObject().has(property.name()))
        selected = selected.getAsJsonObject().get(property.name());
      else if (segment instanceof SourcePath.Index index
          && selected.isJsonArray()
          && index.index() < selected.getAsJsonArray().size())
        selected = selected.getAsJsonArray().get(index.index());
      else throw new IllegalArgumentException("The format must select an existing value");
    }
  }
}
