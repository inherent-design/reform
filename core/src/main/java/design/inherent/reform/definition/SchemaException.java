package design.inherent.reform.definition;

import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import java.io.NotSerializableException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A declaration failure with stable diagnostics, separate from owner admission or runtime effects.
 */
public final class SchemaException extends IllegalArgumentException {
  private static final long serialVersionUID = 1L;
  private final transient ValidationReport report;

  public SchemaException(String code, String message) {
    this(code, message, Map.of());
  }

  public SchemaException(String code, String message, Map<String, String> arguments) {
    this(
        new ValidationReport(
            List.of(
                new Issue(
                    code, Issue.Severity.ERROR, FieldPath.ROOT, List.of(), arguments, message)),
            true));
  }

  public SchemaException(ValidationReport report) {
    super("Schema declaration is invalid");
    this.report = Objects.requireNonNull(report);
    if (report.valid())
      throw new IllegalArgumentException("A schema failure needs a failed report");
  }

  public ValidationReport report() {
    return report;
  }

  SchemaException withDocument(DocumentId document) {
    return new SchemaException(
        new ValidationReport(
            report.issues().stream()
                .map(
                    issue -> {
                      var arguments = new java.util.LinkedHashMap<>(issue.arguments());
                      arguments.put("document", document.toString());
                      return new Issue(
                          issue.code(),
                          issue.severity(),
                          issue.path(),
                          issue.related(),
                          arguments,
                          issue.fallback());
                    })
                .toList(),
            report.complete()));
  }

  @Serial
  private void writeObject(ObjectOutputStream ignored) throws NotSerializableException {
    throw new NotSerializableException("Use explicit schema diagnostics, not Java serialization");
  }

  @Serial
  private void readObject(ObjectInputStream ignored) throws NotSerializableException {
    throw new NotSerializableException("Schema failures cannot be deserialized");
  }
}
