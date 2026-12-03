# Configuration workflow design

The shared workflow connects selecting, editing, understanding, reviewing, saving, and inspecting outcomes over the same original owner. [Workflows](../development/client-workflows.md), [composition](../development/composition.md), and [presentation](../development/presentation.md) describe implemented APIs.

## Shared scope and ownership

re:form supplies selector/manual-ID containment, chooser layout, form/metadata navigation, captured review, document actions, source/conflict/import/close decisions, and operation/result presentation. Applications supply definitions, purpose, source facts, authority, persistence, and actual effects.

Searching, choosing, and inspecting are separate actions. Manual repair stays contained. Immediate effects use effect-named actions, while result navigation opens the actual retained result. Navigation follows the authored composition rather than a reordered schema.

## Review families

| Task                         | Expected UX                                                                                     |
| ---------------------------- | ----------------------------------------------------------------------------------------------- |
| Choose or repair a value     | Search and inspect, then explicitly stage a selection or repair without saving                  |
| Understand a draft or source | Distinguish authored input, saved data, effective observation, and application requirements     |
| Review changes               | Compare the captured values and complete validation before exact conditional submission         |
| Resolve a conflict           | Keep explicit choices and invalid input until the original owner can accept the complete result |
| Run work                     | Name the effect, retain progress/outcome, and provide actual result/recovery navigation         |
| Leave a dirty editor         | Offer the original owner's deliberate close decision without discarding unrelated drafts        |

## Responsive task presentation

Prefer adjacent primary/task content when measured space supports it. Otherwise stack or focus the same semantic relationships in authored order. The layout changes placement, not the task, owner, source, or action scope.

Retain query, caret/selection, highlighted item, raw manual input, field draft/history, viewport, and valid focus through reflow and auxiliary navigation. An unavailable source does not make a retained ID invalid, and searching does not accept the highlighted value.

## Feedback and effects

Use persistent local feedback beside the affected control. Successful Save, application failure, cancellation request, and unknown entered outcome remain distinct. Preserve confirmed writes and direct reconciliation before retrying an uncertain effect.

Keep technical IDs, revisions, and complete diagnostics available through inspection while routine controls use readable declared names. A rendered link or copied path does not prove that an external application opened it.

## Shared configuration task contract

A task reads admitted cached input, supplies an explicit close/return boundary, and enters effects through the original services. Initial factory failure returns to the origin; later refresh failure retains useful admitted content and feedback. Hiding suspends callbacks while retained editor state keeps its original lifetime.

[Construction](presentation-0.4-api.md#responsive-task-presentation) explains the declaration boundary. [Verification](../development/verification.md#workspaces-and-navigation) records measured native task and return behavior.
