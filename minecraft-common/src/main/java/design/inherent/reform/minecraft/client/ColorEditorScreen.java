package design.inherent.reform.minecraft.client;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.minecraft.client.ui.ScalarSliderParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ColorDisplay;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.SectionNavigation;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** One auxiliary session; raw proposal input never becomes another accepted document draft. */
final class ColorEditorScreen<T, V> extends FormHostScreen {
  private final ColorView view;

  ColorEditorScreen(FieldEditors.Request<T> request, ColorDisplay<V> display) {
    super(text("title", "Edit color"));
    view = new ColorView(request, display);
  }

  private static Component text(String id, String fallback, Object... arguments) {
    return Component.translatableWithFallback("reform.color." + id, fallback, arguments);
  }

  @Override
  protected void init() {
    suspendView();
    try {
      mount(view);
    } catch (RuntimeException | Error primary) {
      suspendView();
      view.failedOpening(primary);
      try {
        view.request.finish();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != primary) primary.addSuppressed(cleanup);
      }
      throw primary;
    }
  }

  @Override
  protected void beforeRebuild() {
    view.preserve();
  }

  private final class ColorView extends FormView {
    private final FieldEditors.Request<T> request;
    private final ColorDisplay<V> display;
    private final OwnerContext lifetime;
    private final UiScope scope;
    private final FieldBinding<T, V> binding;
    private final UiValueGesture<V> gesture;
    private final UiDisclosure disclosure;
    private final Map<ColorDisplay.Channel, EditBox> inputs =
        new EnumMap<>(ColorDisplay.Channel.class);
    private final Map<String, ValidationReport> invalid = new LinkedHashMap<>();
    private final List<EditBox> allInputs = new ArrayList<>();
    private final List<ChannelSlider<?>> sliders = new ArrayList<>();
    private UiValueGesture.Capture capture;
    private UiActionResult.Pending submitted;
    private V proposal;
    private ColorDisplay.Projection projection;
    private EditBox hex;
    private ColorSwatchWidget swatch;
    private Button stage, cancel;
    private FormPanel panel;
    private FormChrome chrome;
    private Object generation;
    private SectionNavigation.Bookmark viewport;
    private String focus;
    private Component notice = Component.empty();
    private boolean closed, syncing, mounted, windowWasActive, rebuild;

    ColorView(FieldEditors.Request<T> request, ColorDisplay<V> display) {
      super(ColorEditorScreen.this.title);
      this.request = request;
      this.display = display;
      var client = Minecraft.getInstance();
      lifetime =
          new OwnerContext(
              client::execute,
              ClientSettingsRuntime.workers(),
              ClientSettingsRuntime::requireClientThread,
              OwnerContext.Limits.STANDARD);
      scope = UiScope.borrow(lifetime, UiLimits.STANDARD);
      try {
        binding = request.bind(scope, display.type());
        var field = binding.state().snapshot().value();
        disclosure = binding.state().disclosure();
        proposal =
            field
                .value()
                .orElseThrow(
                    () ->
                        new PolicyRefusal(
                            "color.input_invalid",
                            "Repair the draft value before opening the color editor."));
        gesture =
            display.encoding() == ColorDisplay.Encoding.RECORD_CHANNELS
                ? binding.recordGesture(scope, display.recordFields())
                : binding.gesture(scope);
        var started = gesture.begin(proposal);
        if (started.result() instanceof UiActionResult.Refused refused)
          throw new PolicyRefusal(refused.report());
        capture = started.capture().orElseThrow();
        projection = display.project(proposal).value().orElse(null);
      } catch (RuntimeException | Error failure) {
        lifetime.close();
        throw failure;
      }
    }

    void preserve() {
      if (panel == null) return;
      viewport = panel.bookmark();
      focus = panel.focusKey();
    }

    private boolean editable() {
      return !closed
          && isCurrent()
          && capture != null
          && submitted == null
          && disclosure.allowed()
          && request.current()
          && binding.state().snapshot().value().editing().available()
          && gesture.state().snapshot().value().phase() == UiValueGesture.Phase.ACTIVE;
    }

    private EditBox input(Component label, String value) {
      var input =
          new FormEditBox(font, 0, 0, 180, 20, label) {
            @Override
            public void insertText(String text) {
              int start = Math.min(getCursorPosition(), selection());
              int end = Math.max(getCursorPosition(), selection());
              if ((long) getValue().length() - (end - start) + text.length()
                  > maximumCharacters()) {
                notice =
                    ColorEditorScreen.text(
                        "input_limit",
                        "No text was inserted: the color input exceeds this control's character limit.");
                rebuild = true;
                return;
              }
              super.insertText(text);
            }
          };
      input.setMaxLength(4096);
      input.setValue(value);
      allInputs.add(input);
      return input;
    }

    private Component channelName(ColorDisplay.Channel channel) {
      return switch (channel) {
        case RED -> text("red", "Red");
        case GREEN -> text("green", "Green");
        case BLUE -> text("blue", "Blue");
        case ALPHA -> text("alpha", "Alpha");
      };
    }

    private void createInputs() {
      for (var channel : display.channels()) {
        var raw = projection == null ? "" : projection.channels().get(channel).toPlainString();
        var input = input(channelName(channel), raw);
        input.setResponder(
            value -> {
              if (!syncing && editable())
                changed(channel.name(), display.withChannel(proposal, channel, value));
            });
        inputs.put(channel, input);
      }
      hex =
          input(
              text(
                  display.alpha() ? "hex_rgba" : "hex_rgb",
                  display.alpha() ? "Hex RGB + alpha" : "Hex RGB"),
              projection == null ? "" : projection.losslessHex().orElse(""));
      hex.setMaxLength(9);
      hex.setResponder(
          value -> {
            if (syncing || !editable()) return;
            if (changed("hex", display.fromHex(proposal, value))) {
              invalid.clear();
              syncing = true;
              try {
                for (var channel : display.channels())
                  inputs.get(channel).setValue(projection.channels().get(channel).toPlainString());
              } finally {
                syncing = false;
              }
            }
          });
      swatch = new ColorSwatchWidget();
      var tuning =
          scope.local(
              new ViewStateKey<>(
                  DocumentId.parse("reform:color_slider_tuning"),
                  RecordTypes.record(ScalarSliderParts.Tuning.class).build()),
              ScalarSliderParts.Tuning.DEFAULT);
      for (var channel : display.channels()) {
        var type = display.channelType(channel);
        if (projection != null
            && type.shape() instanceof ValueShape.Scalar scalar
            && scalar.numericDisplay().flatMap(value -> value.slider()).isPresent())
          sliders.add(new ChannelSlider<>(channel, type, tuning));
      }
    }

    /** A slider edits only one local proposal cell; Stage remains the sole document command. */
    private final class ChannelSlider<N extends Number> {
      final ColorDisplay.Channel channel;
      final ValueType<N> type;
      final UiLocal<N> local;
      final ScalarSliderParts.Control<N> control;
      final ScalarSliderWidget<N> widget;
      final UiRead<ScalarSliderParts.Tuning> tuning;
      N accepted;

      ChannelSlider(
          ColorDisplay.Channel channel,
          ValueType<N> type,
          UiRead<ScalarSliderParts.Tuning> tuning) {
        this.channel = channel;
        this.type = type;
        this.tuning = tuning;
        var leaf = scope.child();
        accepted = decode();
        local =
            leaf.local(
                new ViewStateKey<>(
                    DocumentId.parse(
                        "reform:color_slider_" + channel.name().toLowerCase(java.util.Locale.ROOT)),
                    type),
                accepted);
        control =
            ScalarSliderParts.local(
                    UiText.of(channelName(channel)),
                    UiText.of(Component.empty()),
                    type,
                    local,
                    tuning)
                .attach(leaf);
        widget = new ScalarSliderWidget<>(channelName(channel), control);
        widget.setTooltip(Tooltip.create(sliderHelp()));
      }

      private N decode() {
        return type.codec()
            .parse(JsonOps.INSTANCE, new JsonPrimitive(projection.channels().get(channel)))
            .getOrThrow();
      }

      String id() {
        return "color:" + channel.name();
      }

      void bind() {
        var token = generation;
        widget.bind(
            channelName(channel),
            control.presentation(),
            tuning.snapshot().value(),
            () -> generation == token && sliderReady(this) && panel.nativeCallbackAllowed(id()),
            work -> {
              scope.refreshObservations();
              if (generation == token && sliderReady(this) && panel.nativeCallbackAllowed(id())) {
                work.run();
                updateEnabled();
              }
            },
            result -> {
              if (result instanceof UiActionResult.Refused refused) {
                notice = reason(refused.report());
                rebuild = true;
              }
            });
      }

      void mount() {
        bind();
        ClientControls.theme(widget, theme());
      }

      Component rangeHelp() {
        var scalar = (ValueShape.Scalar) type.shape();
        var domain = scalar.domain();
        return text(
            "adjustment_range",
            "Adjustment range: %s; step: %s.",
            (domain.minimumInclusive() ? "[" : "(")
                + domain.minimum().toPlainString()
                + ", "
                + domain.maximum().toPlainString()
                + (domain.maximumInclusive() ? "]" : ")"),
            scalar.numericDisplay().orElseThrow().step().toPlainString());
      }

      void poll() {
        widget.active = sliderReady(this);
        widget.poll();
        var value = local.snapshot().value();
        if (!type.equivalent(accepted, value)) {
          accepted = value;
          var raw = type.codec().encodeStart(JsonOps.INSTANCE, value).getOrThrow().getAsString();
          if (changed(channel.name(), display.withChannel(proposal, channel, raw))) {
            syncing = true;
            try {
              inputs.get(channel).setValue(raw);
            } finally {
              syncing = false;
            }
          }
        } else if (!widget.hasCapturedInteraction()) {
          var current = decode();
          if (!type.equivalent(value, current)) {
            local.replace(current);
            accepted = current;
          }
        }
        bind();
        if (widget.hasCapturedInteraction()) {
          var preview = display.withChannel(proposal, channel, control.presentation().canonical());
          swatch.synchronize(
              preview.value().flatMap(v -> display.project(v).value()).orElse(projection));
        }
      }
    }

    private Component sliderHelp() {
      return text(
          "slider_help",
          "Drag or use arrow keys to adjust the proposal; Shift drags more slowly. Escape cancels the adjustment. Stage color edits the draft once; text entry stays exact.");
    }

    private boolean adjusting() {
      return sliders.stream().anyMatch(slider -> slider.widget.hasCapturedInteraction());
    }

    private boolean sliderReady(ChannelSlider<?> slider) {
      return editable()
          && invalid.isEmpty()
          && sliders.stream()
              .noneMatch(other -> other != slider && other.widget.hasCapturedInteraction());
    }

    private boolean changed(String id, ColorDisplay.Result<V> result) {
      if (!result.accepted()) {
        invalid.put(id, result.report());
        rebuild = true;
        return false;
      }
      var next = result.value().orElseThrow();
      var updated = gesture.update(capture, next);
      if (updated instanceof UiActionResult.Refused refused) {
        invalid.put(id, refused.report());
        rebuild = true;
        return false;
      }
      invalid.remove(id);
      proposal = next;
      projection = display.project(next).value().orElse(null);
      notice = result.report().issues().isEmpty() ? Component.empty() : reason(result.report());
      if (!id.equals("hex") && !invalid.containsKey("hex")) {
        syncing = true;
        try {
          hex.setValue(projection == null ? "" : projection.losslessHex().orElse(""));
        } finally {
          syncing = false;
        }
      }
      rebuild = true;
      return true;
    }

    private Component reason(ValidationReport report) {
      return ClientStatusScreen.reason(report, text("unavailable", "Color input is unavailable."));
    }

    @Override
    protected void init() {
      mounted = true;
      generation = new Object();
      var token = generation;
      if (hex == null) createInputs();
      stage =
          ClientControls.action(
                  font,
                  text("stage", "Stage color"),
                  () -> {
                    if (generation == token && editable() && invalid.isEmpty() && !adjusting())
                      stage();
                  },
                  theme())
              .build();
      stage.setTooltip(
          Tooltip.create(
              text("stage_help", "Edit the draft once. This does not save or apply it.")));
      cancel =
          ClientControls.action(
                  font,
                  capture == null ? text("return", "Return to form") : text("cancel", "Cancel"),
                  () -> {
                    if (generation == token && !closed && isCurrent() && submitted == null)
                      finish(false);
                  },
                  theme())
              .build();
      chrome =
          new FormChrome(
              minecraft,
              new FormGeometry.Placement(left, top, width, height),
              title,
              request.contextLabel(),
              Component.empty(),
              List.of(stage, cancel),
              theme());
      panel = chrome.panel();
      panel.disclosure("color", disclosure, UiLimits.STANDARD.maximumDependencies());
      panel.row(
          "color:field",
          request.title(),
          text(
              "proposal",
              "Unstaged proposal. Stage color edits the draft; Cancel discards this proposal."));
      panel.row(
          "color:space",
          text("space", "Channel space"),
          display.space() == ColorDisplay.Space.SRGB
              ? text("srgb", "sRGB")
              : text("linear_srgb", "Linear sRGB"));
      display
          .packing()
          .ifPresent(
              order ->
                  panel.row(
                      "color:storage",
                      text("storage", "Stored byte order"),
                      Component.literal(order.name())));
      display
          .hexFormat()
          .ifPresent(
              format ->
                  panel.row(
                      "color:prefix",
                      text("prefix", "Stored hex prefix"),
                      Component.literal(format.prefix())));
      panel.row(
          "color:range_explanation",
          Component.empty(),
          text(
              "range_explanation",
              "Channel values keep this field's precision. The swatch uses the display black and white values below."));
      for (var channel : display.channels()) {
        var range = display.range(channel);
        var help =
            text(
                channel == ColorDisplay.Channel.ALPHA ? "alpha_range" : "range",
                channel == ColorDisplay.Channel.ALPHA
                    ? "Transparent: %s; opaque: %s."
                    : "Display black: %s; display white: %s.",
                range.black().toPlainString(),
                range.white().toPlainString());
        var problem = invalid.get(channel.name());
        if (problem != null) help = help.copy().append("\n").append(reason(problem));
        var slider = sliders.stream().filter(value -> value.channel == channel).findFirst();
        if (slider.isPresent()) {
          var adjustment = slider.orElseThrow();
          help = help.copy().append("\n").append(adjustment.rangeHelp());
          adjustment.mount();
          adjustment.widget.setTooltip(
              Tooltip.create(help.copy().append("\n").append(sliderHelp())));
          panel.row(
              "color:" + channel.name(),
              channelName(channel),
              help,
              inputs.get(channel),
              adjustment.widget);
        } else {
          panel.row("color:" + channel.name(), channelName(channel), help, inputs.get(channel));
        }
        inputs.get(channel).setTooltip(Tooltip.create(help));
      }
      var hexHelp =
          text(
              "hex_help",
              display.alpha()
                  ? "Enter #RRGGBBAA in the declared channel space. This explicitly chooses 8-bit channel values."
                  : "Enter #RRGGBB in the declared channel space. This explicitly chooses 8-bit channel values.");
      if (invalid.containsKey("hex"))
        hexHelp = hexHelp.copy().append("\n").append(reason(invalid.get("hex")));
      if (projection != null && projection.losslessHex().isEmpty() && !invalid.containsKey("hex"))
        hexHelp =
            hexHelp
                .copy()
                .append("\n")
                .append(
                    text(
                        "hex_inexact",
                        "The current value has no lossless 8-bit hex representation. Numeric values are retained."));
      hex.setTooltip(Tooltip.create(hexHelp));
      panel.row("color:hex", text("hex", "Hex"), hexHelp, hex);
      swatch.synchronize(projection);
      panel.row(
          "color:swatch",
          text("swatch", "Display swatch"),
          projection == null
              ? text(
                  "swatch_unavailable", "Display swatch unavailable; the stored value is retained.")
              : projection.displayClipped()
                  ? text(
                      "swatch_clipped",
                      "Clipped to the display range; stored values are unchanged.")
                  : text(
                      "swatch_help",
                      "An 8-bit sRGB display preview. It does not replace the stored values."),
          swatch);
      if (!notice.getString().isEmpty()) panel.row("color:notice", Component.empty(), notice);
      chrome.mountActions(this::addRenderableWidget, panel);
      panel.finish(0);
      if (viewport != null) panel.restore(viewport);
      addRenderableWidget(panel);
      setFocused(panel);
      if (focus == null) panel.focusVisibleControl();
      else panel.restoreFocus(focus);
      updateEnabled();
    }

    private void updateEnabled() {
      var ready = editable();
      for (var input : allInputs) input.setEditable(ready && !adjusting());
      stage.active = ready && invalid.isEmpty() && !adjusting();
      cancel.active = submitted == null && !closed;
    }

    private void stage() {
      var result = gesture.commit(capture);
      if (result instanceof UiActionResult.Pending pending) {
        submitted = pending;
        capture = null;
        notice = text("staging", "Staging color…");
      } else if (result instanceof UiActionResult.Refused refused) {
        capture = null;
        notice = reason(refused.report());
      }
      rebuild = true;
    }

    @Override
    public void tick() {
      if (closed || !isCurrent()) return;
      scope.refreshObservations();
      boolean activeWindow = Minecraft.getInstance().isWindowActive();
      if (activeWindow) windowWasActive = true;
      if (capture != null
          && (!disclosure.allowed()
              || !request.current()
              || !binding.state().snapshot().value().editing().available()
              || gesture.state().snapshot().value().phase() != UiValueGesture.Phase.ACTIVE
              || windowWasActive && !activeWindow)) {
        for (var slider : sliders) slider.widget.suspend();
        gesture.cancel(capture);
        capture = null;
        notice =
            text(
                "proposal_cancelled",
                "The color proposal is no longer active. Cancel and reopen this editor from the current field.");
        rebuild = true;
      }
      if (projection != null) swatch.synchronize(projection);
      for (var slider : sliders) slider.poll();
      if (submitted != null && submitted.operation().completion().toCompletableFuture().isDone()) {
        var pending = submitted;
        submitted = null;
        try {
          var result = pending.operation().completion().toCompletableFuture().join();
          if (result.state()
              == design.inherent.reform.operation.OperationSnapshot.State.COMPLETED) {
            finish(true);
            return;
          }
          notice = reason(result.report());
        } catch (RuntimeException unknown) {
          notice =
              text(
                  "outcome_unknown",
                  "The color edit outcome is unknown. Return to the form and inspect the draft before trying again.");
        }
        rebuild = true;
      }
      if (rebuild) {
        rebuild = false;
        preserve();
        rebuildWidgets();
      } else updateEnabled();
    }

    private void finish(boolean staged) {
      if (closed) return;
      if (!staged && capture != null) gesture.cancel(capture);
      closed = true;
      for (var slider : sliders) slider.widget.suspend();
      lifetime.close();
      request.finish();
    }

    private void failedOpening(Throwable primary) {
      if (closed) return;
      closed = true;
      for (var slider : sliders) {
        try {
          slider.widget.suspend();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != primary) primary.addSuppressed(cleanup);
        }
      }
      try {
        lifetime.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != primary) primary.addSuppressed(cleanup);
      }
    }

    @Override
    public void onClose() {
      if (submitted == null && !closed) finish(false);
    }

    @Override
    public void removed() {
      if (closed || !mounted) return;
      closed = true;
      for (var slider : sliders) slider.widget.suspend();
      lifetime.close();
      request.abandon();
    }

    @Override
    public void render(FormCanvas canvas, int x, int y, float delta) {
      if (!disclosure.allowed()) return;
      super.render(canvas, x, y, delta);
      chrome.render(canvas);
    }

    @Override
    public Component getNarrationMessage() {
      return disclosure.allowed()
          ? title.copy().append("\n").append(notice)
          : text("unavailable", "Color input is unavailable.");
    }
  }
}
