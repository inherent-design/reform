package design.inherent.reform.definition;

import design.inherent.reform.edit.DraftTypes;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Structured complete-value validation, routed through the actual declared type. */
public final class Problems {
  private final ValueType<?> type;
  private final List<Issue> issues = new ArrayList<>();
  private boolean complete = true;

  Problems(ValueType<?> type) {
    this.type = type;
  }

  public void error(String code, String primary, String fallback, String... related) {
    error(
        code,
        FieldPath.ROOT.field(primary),
        fallback,
        Arrays.stream(related).map(id -> FieldPath.ROOT.field(id)).toArray(FieldPath[]::new));
  }

  public void error(String code, FieldPath primary, String fallback, FieldPath... related) {
    add(
        new Issue(
            code, Issue.Severity.ERROR, primary, List.of(related), java.util.Map.of(), fallback));
  }

  public void add(Issue issue) {
    if (issues.size() >= RecordTypes.Limits.CONFIGURATION.maximumFields()) {
      if (complete)
        issues.add(
            Issue.error(
                "schema.issue_budget",
                FieldPath.ROOT,
                "Validation exceeded its diagnostic allowance."));
      complete = false;
      return;
    }
    try {
      DraftTypes.declaredAt(type, issue.path());
      for (var path : issue.related()) DraftTypes.declaredAt(type, path);
      issues.add(issue);
    } catch (IllegalArgumentException undeclared) {
      complete = false;
      issues.add(
          Issue.error(
              "schema.issue_path", FieldPath.ROOT, "Validation referred to an undeclared field."));
    }
  }

  public ValidationReport report() {
    return new ValidationReport(issues, complete);
  }
}
