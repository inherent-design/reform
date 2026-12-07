package design.inherent.reform.minecraft.client.ui;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.NumericInput;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

/** Raw UI buffers only. Complete values enter through the original subject binding on submit. */
final class SubjectInputs<V> {
  record Stamp(String basis, long revision) {}

  private record Raw(String basis, UiTextBuffer buffer, boolean edited, boolean uncertain) {}

  private static final FieldKey<String> BASIS = FieldKey.of("basis", ValueTypes.text(128));
  private static final FieldKey<String> TEXT = FieldKey.of("text", ValueTypes.text(4096));
  private static final FieldKey<Integer> CARET = FieldKey.of("caret", ValueTypes.integer(0, 4096));
  private static final FieldKey<Integer> ANCHOR =
      FieldKey.of("anchor", ValueTypes.integer(0, 4096));
  private static final FieldKey<Boolean> EDITED = FieldKey.of("edited", ValueTypes.bool());
  private static final FieldKey<Boolean> UNCERTAIN = FieldKey.of("uncertain", ValueTypes.bool());
  private static final ValueType<Raw> RAW_TYPE =
      RecordType.<Raw>builder(
              values ->
                  new Raw(
                      values.get(BASIS),
                      new UiTextBuffer(values.get(TEXT), values.get(CARET), values.get(ANCHOR)),
                      values.get(EDITED),
                      values.get(UNCERTAIN)))
          .field(BASIS, Raw::basis)
          .field(TEXT, value -> value.buffer().text())
          .field(CARET, value -> value.buffer().caret())
          .field(ANCHOR, value -> value.buffer().anchor())
          .field(EDITED, Raw::edited)
          .field(UNCERTAIN, Raw::uncertain)
          .build();
  private final UiScope scope;
  private final UiBinding<V> binding;
  private final ValueType<V> type;
  private final ValueShape.Scalar shape;
  private final Supplier<String> basis;
  private final UiRead<?> subject;
  private final UiLocal<Raw> raw;
  private final UiRead<UiTextBuffer.State<Stamp>> displayed;
  private final UiRead<Raw> rawObserved;
  private final int maximum;

  SubjectInputs(
      UiScope scope,
      UiBinding<V> binding,
      ValueType<V> type,
      ValueShape.Scalar shape,
      Supplier<String> basis,
      UiRead<?> subject) {
    this.scope = scope;
    this.binding = binding;
    this.type = type;
    this.shape = shape;
    this.basis = basis;
    this.subject = subject;
    maximum =
        shape.kind() == ValueShape.ScalarKind.TEXT ? Math.min(4096, shape.maximumLength()) : 4096;
    raw =
        scope
            .child()
            .local(
                new design.inherent.reform.presentation.ViewStateKey<>(
                    DocumentId.parse("reform:subject_raw_input"), RAW_TYPE),
                new Raw(
                    basis.get(),
                    UiTextBuffer.atEnd(format(binding.value().snapshot().value())),
                    false,
                    false));
    rawObserved =
        scope.derive(
            key("raw_read", value -> 96L + 2L * value.buffer().text().length()),
            List.of(raw),
            in -> in.value(raw));
    displayed =
        scope.derive(
            key("displayed", value -> 128L + 2L * value.buffer().text().length()),
            List.of(subject, binding.value(), raw),
            in -> {
              var local = in.value(raw);
              var acceptedText = format(in.value(binding.value()));
              var buffer =
                  local.edited() || local.buffer().text().equals(acceptedText)
                      ? local.buffer()
                      : UiTextBuffer.atEnd(acceptedText);
              return new UiTextBuffer.State<>(
                  new Stamp(
                      local.edited() ? local.basis() : basis.get(), raw.snapshot().revision()),
                  buffer);
            });
  }

  TextInputParts<Stamp> parts(UiText label, UiText help) {
    var editing =
        scope.derive(
            key("editing", ignored -> 1024),
            List.of(subject, displayed, rawObserved),
            in -> readiness());
    var changes =
        new UiCommand<UiTextBuffer.Change<Stamp>>() {
          public List<UiRead<?>> dependencies() {
            return List.of(subject, displayed, rawRead());
          }

          public UiAvailability availability() {
            return readiness();
          }

          public UiActionResult invoke(UiTextBuffer.Change<Stamp> edit) {
            return attempt(
                () -> {
                  var ready = readiness();
                  if (!ready.available())
                    return new UiActionResult.Refused(ready.report(), Optional.empty());
                  var current = displayed.snapshot().value();
                  if (!current.stamp().equals(edit.stamp()))
                    return refuse(
                        "subject.input_stale",
                        "This text input changed; use its current selection.");
                  if (edit.buffer().text().length() > maximum
                      || edit.buffer().text().indexOf('\n') >= 0
                      || edit.buffer().text().indexOf('\r') >= 0)
                    return refuse(
                        "subject.input_limit",
                        "Use one line within this control's text allowance.");
                  // Selection alone is not a pending value proposal. Retain its exact buffer,
                  // but follow a later accepted subject rather than blocking an untouched input.
                  var edited =
                      !edit.buffer().text().equals(format(binding.value().snapshot().value()));
                  raw.replace(new Raw(current.stamp().basis(), edit.buffer(), edited, false));
                  return new UiActionResult.Applied();
                });
          }
        };
    var submit =
        new UiCommand<Void>() {
          public List<UiRead<?>> dependencies() {
            return List.of(subject, displayed, rawRead());
          }

          public UiAvailability availability() {
            var ready = readiness();
            if (!ready.available()) return ready;
            try {
              parse(displayed.snapshot().value().buffer().text());
              return ready;
            } catch (RuntimeException invalid) {
              return UiAvailability.blocked(
                  "subject.input_invalid",
                  "Complete a value accepted by this control before submitting.");
            }
          }

          public UiActionResult invoke(Void ignored) {
            return attempt(
                () -> {
                  var ready = availability();
                  if (!ready.available())
                    return new UiActionResult.Refused(ready.report(), Optional.empty());
                  var current = displayed.snapshot().value();
                  if (!current.stamp().basis().equals(basis.get()))
                    return refuse(
                        "subject.input_stale",
                        "The complete subject changed. Discard this input before editing again.");
                  var result = binding.changes().invoke(parse(current.buffer().text()));
                  if (result instanceof UiActionResult.Applied) reset();
                  else if (result instanceof UiActionResult.Pending)
                    raw.replace(new Raw(current.stamp().basis(), current.buffer(), true, true));
                  return result;
                });
          }
        };
    var discard =
        new UiCommand<Void>() {
          public List<UiRead<?>> dependencies() {
            return List.of(subject, binding.value(), rawRead());
          }

          public UiAvailability availability() {
            scope.requireCurrent();
            return rawObserved.snapshot().value().edited()
                ? UiAvailability.READY
                : UiAvailability.blocked(
                    "subject.input_clean", "There is no local input to discard.");
          }

          public UiActionResult invoke(Void ignored) {
            return attempt(
                () -> {
                  var ready = availability();
                  if (!ready.available())
                    return new UiActionResult.Refused(ready.report(), Optional.empty());
                  if (raw.snapshot().value().uncertain())
                    return refuse(
                        "subject.input_unknown",
                        "Inspect the submitted edit before replacing this input.");
                  reset();
                  return new UiActionResult.Applied();
                });
          }
        };
    var step =
        new UiCommand<TextInputParts.Step<Stamp>>() {
          public List<UiRead<?>> dependencies() {
            return List.of(subject, displayed, rawRead());
          }

          public UiAvailability availability() {
            return submit.availability();
          }

          public UiActionResult invoke(TextInputParts.Step<Stamp> request) {
            return attempt(
                () -> {
                  var ready = availability();
                  if (!ready.available())
                    return new UiActionResult.Refused(ready.report(), Optional.empty());
                  var current = displayed.snapshot().value();
                  if (!current.stamp().equals(request.stamp()))
                    return refuse(
                        "subject.input_stale",
                        "This numeric input changed; use its current value.");
                  var value = parse(current.buffer().text());
                  var change =
                      NumericInput.open(shape, new DraftNode.Scalar(format(value)))
                          .edit(current.buffer().text())
                          .step(request.direction());
                  if (!change.accepted()) return refuse("subject.step_refused", change.reason());
                  raw.replace(
                      new Raw(
                          current.stamp().basis(),
                          UiTextBuffer.atEnd(change.input().text()),
                          true,
                          false));
                  return new UiActionResult.Applied();
                });
          }
        };
    return new TextInputParts<>(
        label,
        help,
        displayed,
        changes,
        editing,
        submit,
        Optional.of(discard),
        () -> {},
        maximum,
        shape.numericDisplay().isPresent() ? Optional.of(step) : Optional.empty());
  }

  UiRead<Boolean> clean() {
    return scope.derive(
        new design.inherent.reform.presentation.ViewStateKey<>(
            DocumentId.parse("reform:subject_input_clean"), ValueTypes.bool()),
        List.of(raw),
        in -> !in.value(raw).edited());
  }

  UiText feedback() {
    var text =
        scope.derive(
            key("feedback", value -> 128L + 2L * value.length()),
            List.of(subject, displayed, rawObserved),
            in -> {
              var ready = readiness();
              if (!ready.available())
                return ready.report().issues().stream()
                    .map(issue -> issue.fallback())
                    .findFirst()
                    .orElse("This input is unavailable.");
              if (!in.value(rawObserved).edited()) return "";
              try {
                parse(in.value(displayed).buffer().text());
                return "Press Enter to accept this input, or Escape to discard it.";
              } catch (RuntimeException invalid) {
                return "This input is incomplete or outside its declared domain. Repair it, or press Escape to discard it.";
              }
            });
    return UiText.from(text, Component::literal);
  }

  private UiRead<Raw> rawRead() {
    return rawObserved;
  }

  private UiAvailability readiness() {
    scope.requireCurrent();
    var local = rawObserved.snapshot().value();
    if (local.uncertain())
      return UiAvailability.blocked(
          "subject.input_unknown", "Inspect the submitted edit before trying again.");
    if (local.edited() && !local.basis().equals(basis.get()))
      return UiAvailability.blocked(
          "subject.input_stale",
          "The complete subject changed. Discard this input before editing again.");
    return binding.changes().availability();
  }

  private void reset() {
    raw.replace(
        new Raw(
            basis.get(),
            UiTextBuffer.atEnd(format(binding.value().snapshot().value())),
            false,
            false));
  }

  private String format(V value) {
    var encoded = type.codec().encodeStart(JsonOps.INSTANCE, type.freeze(value)).getOrThrow();
    if (!encoded.isJsonPrimitive())
      throw new IllegalArgumentException("A subject input needs an original scalar codec");
    var result = encoded.getAsString();
    if (result.length() > maximum || result.indexOf('\n') >= 0 || result.indexOf('\r') >= 0)
      throw new IllegalArgumentException(
          "The initial subject input exceeds its single-line allowance");
    return result;
  }

  private V parse(String text) {
    final JsonPrimitive primitive;
    if (shape.kind() == ValueShape.ScalarKind.TEXT) primitive = new JsonPrimitive(text);
    else {
      String canonical = text;
      if (shape.numericDisplay().isPresent()) {
        var mapped =
            shape
                .numericDisplay()
                .orElseThrow()
                .toStored(text, shape.numericDisplay().orElseThrow().canonicalUnit());
        if (mapped.convertedText().isEmpty()) throw new IllegalArgumentException(mapped.reason());
        canonical = mapped.text();
      }
      if (!canonical.matches("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?"))
        throw new IllegalArgumentException("Complete a decimal number");
      primitive = new JsonPrimitive(new BigDecimal(canonical));
    }
    return type.freeze(type.codec().parse(JsonOps.INSTANCE, primitive).getOrThrow());
  }

  private UiActionResult attempt(Supplier<UiActionResult> action) {
    try {
      scope.requireCurrent();
      return action.get();
    } catch (PolicyRefusal failure) {
      return new UiActionResult.Refused(failure.report(), Optional.of(failure));
    } catch (IllegalArgumentException failure) {
      return new UiActionResult.Refused(
          new PolicyRefusal(
                  "subject.input_invalid",
                  "This input could not be accepted; repair or discard it.")
              .report(),
          Optional.of(failure));
    }
  }

  private static UiActionResult refuse(String code, String message) {
    return new UiActionResult.Refused(new PolicyRefusal(code, message).report(), Optional.empty());
  }

  private static <T> UiReadKey<T> key(String id, java.util.function.ToLongFunction<T> weight) {
    return new UiReadKey<>(
        DocumentId.parse("reform:subject_input_" + id),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        32768,
        weight);
  }
}
