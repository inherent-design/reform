package design.inherent.reform.storage;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.serialization.*;
import java.util.OptionalInt;

/**
 * Pure version/value selection. Encoding, paths, and persistence remain the original store's job.
 */
public interface SchemaSourceFormat {
  DocumentId id();

  int revision();

  SourceSchemaValue inspect(String exactSource, JsonLimits limits) throws JsonInputException;

  static SchemaSourceFormat envelope() {
    return Envelope.INSTANCE;
  }

  final class Envelope implements SchemaSourceFormat {
    private static final Envelope INSTANCE = new Envelope();

    private Envelope() {}

    @Override
    public DocumentId id() {
      return DocumentId.parse("reform:json-envelope");
    }

    @Override
    public int revision() {
      return 1;
    }

    @Override
    public SourceSchemaValue inspect(String exactSource, JsonLimits limits)
        throws JsonInputException {
      var parsed = JsonInput.read(exactSource, limits);
      return new SourceSchemaValue(
          OptionalInt.of(JsonEnvelope.schemaVersion(parsed)),
          parsed,
          SourcePath.ROOT.property("values"));
    }
  }
}
