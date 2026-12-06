package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.EditorActor;
import design.inherent.reform.owner.SaveResult;
import design.inherent.reform.validation.ValidationReport;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Native presentation of actual receipts; it never derives effects from an operation state. */
final class CommitFeedback {
  private CommitFeedback() {}

  private static Component text(String key, String fallback) {
    return Component.translatableWithFallback("reform.settings." + key, fallback);
  }

  static OperationScreen.Outcome details(EditorActor.Commit<?> result) {
    var rows = new ArrayList<OperationScreen.Detail>();
    var summary = SaveResult.of(result);
    rows.add(
        new OperationScreen.Detail(
            text("editor_acknowledgement", "Editor acknowledgement"),
            acknowledgement(summary.acknowledgement())));
    summary
        .capturedDraft()
        .ifPresent(
            value ->
                rows.add(
                    OperationScreen.Detail.technical(
                        text("submitted_draft", "Submitted draft"),
                        Component.literal(value.toString()))));
    summary
        .currentDraft()
        .ifPresent(
            value ->
                rows.add(
                    OperationScreen.Detail.technical(
                        text("acknowledged_current_draft", "Draft observed at acknowledgement"),
                        Component.literal(value.toString()))));
    rows.add(
        new OperationScreen.Detail(
            text("result_scope", "Result scope"),
            text(
                "result_scope_help",
                "This result covers the submitted changes. Later edits are separate.")));
    result
        .receipt()
        .ifPresentOrElse(
            receipt -> {
              rows.add(
                  new OperationScreen.Detail(
                      text("persistence", "Persistence"),
                      Component.literal(receipt.persistence().name())));
              rows.add(
                  new OperationScreen.Detail(
                      text("application", "Application"),
                      Component.literal(receipt.application().name())));
              rows.add(
                  new OperationScreen.Detail(
                      text("acknowledgement", "Baseline acknowledgement"),
                      Component.literal(Boolean.toString(receipt.acknowledgesBaseline()))));
              receipt
                  .savedRevision()
                  .ifPresent(
                      value ->
                          rows.add(
                              OperationScreen.Detail.technical(
                                  text("saved_revision", "Saved revision"),
                                  Component.literal(value))));
              if (receipt.baselineOutcomeUnknown())
                rows.add(
                    new OperationScreen.Detail(
                        text("reconcile", "Reconciliation required"),
                        text(
                            "reconcile_help",
                            "Return to the editor and review the saved source or creation context before trying again.")));
              report(
                  rows,
                  text("persistence_diagnostics", "Persistence diagnostics"),
                  receipt.persistenceReport());
              report(
                  rows,
                  text("application_diagnostics", "Application diagnostics"),
                  receipt.applicationReport());
              for (var requirement : receipt.requirements())
                rows.add(
                    new OperationScreen.Detail(
                        Component.literal(requirement.path() + " · " + requirement.kind()),
                        Component.literal(requirement.explanation())));
            },
            () ->
                rows.add(
                    new OperationScreen.Detail(
                        text("receipt_absent", "No owner receipt"),
                        text(
                            "receipt_absent_help",
                            "No persistence or application result was returned. A terminal operation does not establish completed effects."))));
    report(
        rows,
        text("editor_diagnostics", "Editor acknowledgement diagnostics"),
        result.editorReport());
    return new OperationScreen.Outcome(summary(summary), rows);
  }

  private static void report(
      List<OperationScreen.Detail> rows, Component label, ValidationReport report) {
    if (!report.complete())
      rows.add(
          new OperationScreen.Detail(
              label, text("diagnostics_incomplete", "The reported diagnostics are incomplete.")));
    rows.add(
        OperationScreen.Detail.technical(
            label,
            Component.literal("complete=" + report.complete() + ", valid=" + report.valid())));
    for (var issue : report.issues()) {
      rows.add(new OperationScreen.Detail(label, Component.literal(issue.fallback())));
      rows.add(
          OperationScreen.Detail.technical(
              text("diagnostic_details", "Diagnostic details"),
              Component.literal(issue.severity() + " · " + issue.code() + "\n" + issue.path())));
    }
  }

  static Component summary(SaveResult<?> result) {
    var value =
        result
            .receipt()
            .map(CommitFeedback::summary)
            .orElseGet(() -> text("receipt_absent", "No owner receipt"))
            .copy();
    if (result.acknowledgement() == SaveResult.Acknowledgement.NEWER_DRAFT_RETAINED)
      value.append(" · ").append(text("later_draft_retained", "Later edits remain in the editor."));
    if (result.acknowledgement() == SaveResult.Acknowledgement.UNAVAILABLE)
      value
          .append(" · ")
          .append(
              text(
                  "editor_acknowledgement_unavailable",
                  "The editor could not acknowledge this result. Keep the draft and inspect the saved value before saving again."));
    if (!result.editorReport().issues().isEmpty())
      value.append("\n").append(result.editorReport().issues().getFirst().fallback());
    return value;
  }

  private static Component acknowledgement(SaveResult.Acknowledgement value) {
    return switch (value) {
      case NOT_ATTEMPTED ->
          text("editor_acknowledgement_not_attempted", "No draft acknowledgement was attempted");
      case CONFIRMED -> text("editor_acknowledgement_confirmed", "Submitted draft acknowledged");
      case NEWER_DRAFT_RETAINED ->
          text(
              "editor_acknowledgement_later", "Submitted draft acknowledged; later edits retained");
      case UNAVAILABLE ->
          text("editor_acknowledgement_missing", "Editor acknowledgement is unavailable");
    };
  }

  static Component summary(CommitReceipt<?> receipt) {
    if (receipt.persistence() == CommitReceipt.Persistence.NOT_ATTEMPTED
        && receipt.acknowledgesBaseline())
      return receipt.applicationReport().valid()
          ? text("recipe_applied", "Applied to this creation context; no file saved")
          : text(
              "recipe_applied_unobserved",
              "Application confirmed; the accepted recipe could not be observed");
    if (receipt.baselineOutcomeUnknown())
      return receipt.persistence() == CommitReceipt.Persistence.NOT_ATTEMPTED
          ? text(
              "context_outcome_unknown",
              "Application outcome needs review; reopen the recipe from the current creation context")
          : text("outcome_unknown", "The result is unknown. Review it before trying again.");
    if (receipt.persistence() == CommitReceipt.Persistence.NOT_ATTEMPTED
        && receipt.application() == CommitReceipt.Application.APPLIED)
      return text("applied_without_persistence", "Applied; no file was saved");
    if (receipt.persistence() == CommitReceipt.Persistence.SAVED
        || receipt.persistence() == CommitReceipt.Persistence.UNCHANGED) {
      if (receipt.application() == CommitReceipt.Application.STAGED)
        return text("saved_staged", "Saved; review when these changes take effect");
      if (receipt.application() == CommitReceipt.Application.PARTIAL)
        return text("saved_partial", "Saved; only some changes are confirmed as applied");
      if (receipt.persistence() == CommitReceipt.Persistence.UNCHANGED
          && receipt.application() == CommitReceipt.Application.NOT_ATTEMPTED)
        return text("unchanged", "No changes to save");
      return receipt.application() == CommitReceipt.Application.APPLIED
          ? text("saved", "Saved and applied")
          : text(
              "saved_not_applied",
              "Saved; changes are not confirmed as applied. Review the result.");
    }
    return receipt.persistenceReport().issues().isEmpty()
        ? text(
            "receipt_unconfirmed",
            "Saving is not confirmed. Review the result before trying again.")
        : Component.literal(receipt.persistenceReport().issues().getFirst().fallback());
  }
}
