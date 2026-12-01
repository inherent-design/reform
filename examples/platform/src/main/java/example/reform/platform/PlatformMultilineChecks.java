package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import example.reform.platform.mixin.MultilineScrollObservation;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual native multiline input, public stamped edits, and original file/draft/history. */
final class PlatformMultilineChecks implements PlatformFormProbe.Scene {
  private static final String RAW = "line1\r\nline2\nλ😀";
  private static final String OVERFLOW = "W\n".repeat(24) + "end";

  private record InsertionCase(
      String name,
      String before,
      int caret,
      int anchor,
      String inserted,
      String expected,
      int expectedCaret,
      int expectedAnchor) {}

  private static final List<InsertionCase> INSERTIONS =
      List.of(
          new InsertionCase(
              "selected_over_limit",
              "B".repeat(60),
              60,
              58,
              "1234567890",
              "B".repeat(58) + "123456",
              64,
              64),
          new InsertionCase(
              "astral_prefix_no_room", "Q".repeat(63), 63, 63, "😀Z", "Q".repeat(63), 63, 63),
          new InsertionCase(
              "selected_astral_no_room",
              "R".repeat(63) + "S",
              64,
              63,
              "😀",
              "R".repeat(63) + "S",
              64,
              63));

  static CompletionStage<JsonObject> run(ClientRegistration registration, boolean reopened) {
    return PlatformFormProbe.run(
        registration, "MULTILINE", driver -> new PlatformMultilineChecks(driver, reopened));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private final JsonArray insertionBoundaries = new JsonArray();
  private int insertionIndex;
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformData.Values> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OwnerContext observationOwner;
  private UiScope scope;
  private ClientTextInput input;
  private byte[] source;
  private String invalid;
  private int wideContentHeight;
  private design.inherent.reform.operation.OperationHandle<?> undo;
  private design.inherent.reform.operation.OperationHandle<
          design.inherent.reform.owner.EditorActor.Commit<PlatformData.Values>>
      save;
  private final boolean reopened;
  private final String baseline;
  private double scrollBefore;
  private long versionBeforeScroll;
  private int caretBeforeScroll, anchorBeforeScroll;
  private double scrollAtResize;
  private int widthAtScroll;
  private MultiLineEditBox inputAtScroll;
  private int stage, oldWidth;
  private long frame;
  private final int[] width = new int[1], height = new int[1];

  private PlatformMultilineChecks(PlatformFormProbe.Driver driver, boolean reopened) {
    this.driver = driver;
    this.reopened = reopened;
    baseline = reopened ? RAW : "platform";
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private byte[] source() throws Exception {
    return Files.readAllBytes(
        client.gameDirectory.toPath().resolve("config/reform_platform_example/typed_editor.json"));
  }

  private MultilineScrollObservation scroll() {
    return (MultilineScrollObservation) widget();
  }

  private MultiLineEditBox widget() {
    return (MultiLineEditBox)
        editor.form().fieldControl(PlatformTypedEditorExample.LABEL).orElseThrow();
  }

  private ClientTextInput.State state() {
    scope.refreshObservation(input.state());
    return input.state().snapshot().value();
  }

  private UiActionResult replace(String raw, int caret, int anchor) {
    var current = state();
    return input
        .replacements()
        .invoke(
            new ClientTextInput.Replacement(
                current.stamp(), 0, current.raw().length(), raw, caret, anchor));
  }

  private void beginInsertionBoundary() {
    var sample = INSERTIONS.get(insertionIndex);
    check(
        "native insertion fixture admitted: " + sample.name(),
        !(replace(sample.before(), sample.caret(), sample.anchor())
            instanceof UiActionResult.Refused));
    next(208);
  }

  private static JsonArray units(String value) {
    var out = new JsonArray();
    value.chars().forEach(out::add);
    return out;
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Native multiline field"),
                List.of(PlatformTypedEditorExample.form()));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformTypedEditorExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(PlatformTypedEditorExample.DEFINITION);
        if (editor.busy() || editor.form().fieldControl(PlatformTypedEditorExample.LABEL).isEmpty())
          return false;
        check("real native multiline widget is mounted", widget() != null);
        var foreign = NativeClientProbe.foreignMultiline();
        foreign.setValue("unbound");
        foreign.setWidth(196);
        check(
            "unbound native input keeps its original geometry and text",
            foreign.getWidth() == 196 && foreign.getValue().equals("unbound"));
        source = source();
        facts.addProperty("reopenedSavedText", reopened);
        facts.addProperty(
            "loadedLabel",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .label());
        observationOwner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native thread required");
                },
                OwnerContext.Limits.STANDARD);
        scope = UiScope.borrow(observationOwner, UiLimits.STANDARD);
        input = ClientTextInput.bind(scope, editor, PlatformTypedEditorExample.LABEL);
        check("native multiline focus admitted", focus(workflow.screen(), widget()));
        next(2);
      }
      case 2 -> {
        if (!painted()) return false;
        check(
            "actual text capability reads focused original value",
            state().focused()
                && state().raw().equals(baseline)
                && editor
                    .view()
                    .snapshot()
                    .orElseThrow()
                    .inspect()
                    .candidate()
                    .orElseThrow()
                    .value()
                    .label()
                    .equals(baseline));
        if (reopened)
          check("fresh JVM reads exact saved multiline value", state().raw().equals(RAW));
        check(
            "full-length selected text admitted through original input",
            !(replace("A".repeat(64), 64, 0) instanceof UiActionResult.Refused));
        next(201);
      }
      case 201 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "full-length selected text acknowledged before native character",
            state().raw().equals("A".repeat(64))
                && state().caret() == 64
                && state().anchor() == 0
                && widget().isFocused());
        facts.addProperty("selectedReplacementBefore", widget().getValue());
        facts.addProperty("selectedReplacementCaret", state().caret());
        facts.addProperty("selectedReplacementAnchor", state().anchor());
        facts.addProperty(
            "selectedReplacementHandled", NativeClientProbe.character(workflow.screen(), 'Z'));
        next(202);
      }
      case 202 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("selectedReplacementAfter", widget().getValue());
        facts.addProperty("selectedReplacementOwnerRaw", state().raw());
        facts.addProperty("selectedReplacementAfterCaret", state().caret());
        facts.addProperty("selectedReplacementAfterAnchor", state().anchor());
        check(
            "native typing credits selected text at the length limit",
            widget().getValue().equals("Z")
                && state().raw().equals("Z")
                && facts.get("selectedReplacementHandled").getAsBoolean()
                && Arrays.equals(source, source()));
        check(
            "astral text admitted through original input",
            !(replace("X😀", 3, 3) instanceof UiActionResult.Refused));
        next(203);
      }
      case 203 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "astral text and ending caret acknowledged before native deletion",
            state().raw().equals("X😀") && state().caret() == 3 && state().anchor() == 3);
        facts.addProperty(
            "astralBackspaceHandled",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.backspace", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.backspace", false);
        next(204);
      }
      case 204 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("astralBackspaceLength", widget().getValue().length());
        var ownerUnits = new JsonArray();
        state().raw().chars().forEach(ownerUnits::add);
        facts.add("astralBackspaceOwnerUtf16Units", ownerUnits);
        var units = new JsonArray();
        widget().getValue().chars().forEach(units::add);
        facts.add("astralBackspaceUtf16Units", units);
        check(
            "native Backspace removes a whole astral character",
            widget().getValue().equals("X")
                && state().raw().equals("X")
                && facts.get("astralBackspaceHandled").getAsBoolean()
                && Arrays.equals(source, source()));
        facts.addProperty(
            "typedCandidateAfterBackspace",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .label());
        check(
            "native deletion reaches the complete original typed candidate",
            facts.get("typedCandidateAfterBackspace").getAsString().equals("X"));
        check(
            "astral cursor fixture uses the same original input",
            !(replace("X😀", 3, 3) instanceof UiActionResult.Refused));
        next(205);
      }
      case 205 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "native Left key is handled in the multiline input",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.left", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.left", false);
        next(206);
      }
      case 206 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("astralLeftCaret", state().caret());
        check(
            "native Left moves across the complete astral character",
            state().caret() == 1 && state().anchor() == 1 && state().raw().equals("X😀"));
        check(
            "native Right key is handled in the multiline input",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.right", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.right", false);
        next(207);
      }
      case 207 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("astralRightCaret", state().caret());
        check(
            "native Right moves across the complete astral character",
            state().caret() == 3 && state().anchor() == 3 && state().raw().equals("X😀"));
        facts.add("nativeInsertionBoundaries", insertionBoundaries);
        beginInsertionBoundary();
      }
      case 208 -> {
        if (editor.busy() || !painted()) return false;
        var sample = INSERTIONS.get(insertionIndex);
        var current = state();
        check(
            "native insertion starts with original acknowledged input: " + sample.name(),
            current.raw().equals(sample.before())
                && current.caret() == sample.caret()
                && current.anchor() == sample.anchor()
                && widget().isFocused());
        NativeClientProbe.insertMultiline(widget(), sample.inserted());
        next(209);
      }
      case 209 -> {
        if (editor.busy() || !painted()) return false;
        var sample = INSERTIONS.get(insertionIndex);
        var current = state();
        var candidate = editor.view().snapshot().orElseThrow().inspect().candidate();
        var observed = new JsonObject();
        observed.addProperty("name", sample.name());
        observed.addProperty("route", "native_buffer_insertText");
        observed.add("widgetUnits", units(widget().getValue()));
        observed.add("ownerUnits", units(current.raw()));
        observed.addProperty("candidatePresent", candidate.isPresent());
        candidate.ifPresent(value -> observed.add("candidateUnits", units(value.value().label())));
        observed.addProperty("caret", current.caret());
        observed.addProperty("anchor", current.anchor());
        observed.addProperty("sourceUnchanged", Arrays.equals(source, source()));
        insertionBoundaries.add(observed);
        check(
            "native insertion respects selection and complete code points: " + sample.name(),
            widget().getValue().equals(sample.expected())
                && current.raw().equals(sample.expected())
                && current.caret() == sample.expectedCaret()
                && current.anchor() == sample.expectedAnchor()
                && candidate.isPresent()
                && candidate.orElseThrow().value().label().equals(sample.expected())
                && observed.get("sourceUnchanged").getAsBoolean());
        if (++insertionIndex < INSERTIONS.size()) {
          beginInsertionBoundary();
          break;
        }
        check(
            "public raw replacement admitted",
            !(replace(RAW, 3, 1) instanceof UiActionResult.Refused));
        next(3);
      }
      case 3 -> {
        if (editor.busy() || !painted()) return false;
        var current = state();
        check(
            "CRLF LF Unicode and directed selection retained",
            current.raw().equals(RAW)
                && current.caret() == 3
                && current.anchor() == 1
                && widget().getValue().equals(RAW));
        check(
            "same original owner receives complete typed value",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .label()
                .equals(RAW));
        check("raw edit does not save", Arrays.equals(source, source()));
        var mounted = widget();
        mounted.active = false;
        check(
            "disabled native text key is inert",
            !NativeClientProbe.key(mounted, "key.keyboard.enter", true)
                && mounted.getValue().equals(RAW));
        mounted.active = true;
        int split = RAW.indexOf("😀") + 1;
        var malformed =
            input
                .replacements()
                .invoke(new ClientTextInput.Replacement(current.stamp(), split, split, "x", 0, 0));
        check(
            "split surrogate replacement refuses without mutation",
            malformed instanceof UiActionResult.Refused && state().raw().equals(RAW));
        check(
            "over-limit text refuses rather than truncating",
            replace("x".repeat(65), 0, 0) instanceof UiActionResult.Refused
                && state().raw().equals(RAW));
        var firstLine = new StringBuilder("blocked");
        int available = widget().getWidth() - widget().scrollbarWidth() - 8;
        while (firstLine.length() + 1 + "\nline2".length() <= current.maximumCharacters()
            && client.font.width(firstLine + "W") <= available) firstLine.append("W");
        invalid = firstLine + "\nline2";
        facts.addProperty("invalidFirstLineWidth", client.font.width(firstLine.toString()));
        check(
            "invalid complete domain input still stages",
            !(replace(invalid, 3, 1) instanceof UiActionResult.Refused));
        next(4);
      }
      case 4 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "original complete validation blocks Save and retains invalid raw",
            !editor.canSubmit()
                && !editor.view().validation().valid()
                && state().raw().equals(invalid));
        var stale = state().stamp();
        check(
            "selection-only input command admitted",
            !(replace(invalid, 2, 0) instanceof UiActionResult.Refused));
        var refused =
            input.replacements().invoke(new ClientTextInput.Replacement(stale, 0, 0, "x", 0, 0));
        check(
            "old directed-input stamp refuses",
            refused instanceof UiActionResult.Refused && state().raw().equals(invalid));
        next(5);
      }
      case 5 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "selected invalid input acknowledged before resize",
            state().caret() == 2 && state().anchor() == 0 && state().focused());
        oldWidth = widget().getWidth();
        wideContentHeight = widget().getInnerHeight();
        facts.addProperty("wideInvalidContentHeight", wideContentHeight);
        check(
            "wide native text has only its two explicit lines",
            wideContentHeight == 2 * client.font.lineHeight);
        stage = 90;
        driver.capture("multiline-before-wrap.png", () -> stage = 51);
      }
      case 51 -> {
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(6);
      }
      case 6 -> {
        if (editor.busy() || !painted()) return false;
        var current = state();
        facts.addProperty("beforeWidth", oldWidth);
        facts.addProperty("afterWidth", widget().getWidth());
        facts.addProperty("rawAfterResize", current.raw());
        facts.addProperty("caret", current.caret());
        facts.addProperty("anchor", current.anchor());
        facts.addProperty("focused", current.focused());
        check("actual native input width changes", oldWidth != widget().getWidth());
        facts.addProperty("narrowInvalidContentHeight", widget().getInnerHeight());
        check(
            "invalid first line crosses the narrower native content offer",
            facts.get("invalidFirstLineWidth").getAsInt()
                > widget().getWidth() - widget().scrollbarWidth() - 8);
        check(
            "native wrapping follows the newly assigned width immediately",
            widget().getInnerHeight() == wideContentHeight + client.font.lineHeight);
        check(
            "native reflow retains invalid raw directed selection focus and editor",
            current.raw().equals(invalid)
                && current.caret() == 2
                && current.anchor() == 0
                && current.focused()
                && workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor
                && !editor.canSubmit());
        check("reflow and validation do not save", Arrays.equals(source, source()));
        stage = 90;
        driver.capture("multiline-reflow.png", () -> stage = 7);
      }
      case 7 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        next(70);
      }
      case 70 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "restore original text through same owner",
            !(replace(baseline, baseline.length(), baseline.length())
                instanceof UiActionResult.Refused));
        next(8);
      }
      case 8 -> {
        if (editor.busy() || !painted() || editor.dirty()) return false;
        check("restored native multiline focus", focus(workflow.screen(), widget()));
        next(80);
      }
      case 80 -> {
        if (!painted()) return false;
        check(
            "native Enter inserts a line",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", false);
        next(9);
      }
      case 9 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "native Enter uses original raw draft without Save",
            state().raw().equals(baseline + "\n") && Arrays.equals(source, source()));
        undo =
            editor
                .actions()
                .undo(design.inherent.reform.operation.OperationDescriptor.EntryPoint.GUI);
        next(10);
      }
      case 10 -> {
        if (!undo.snapshot().terminal() || editor.busy() || !painted()) return false;
        check(
            "one owner Undo restores the preceding text",
            state().raw().equals(baseline) && !editor.dirty());
        check(
            "finite overflow text admitted through original input",
            !(replace(OVERFLOW, 0, 0) instanceof UiActionResult.Refused));
        next(12);
      }
      case 12 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "native multiline content actually overflows finite viewport",
            widget().getInnerHeight() > widget().getHeight() && state().raw().equals(OVERFLOW));
        scrollBefore = scroll().reformProbe$scroll();
        versionBeforeScroll = editor.view().snapshot().orElseThrow().version();
        caretBeforeScroll = state().caret();
        anchorBeforeScroll = state().anchor();
        facts.addProperty("overflowHeight", widget().getInnerHeight());
        facts.addProperty("viewportHeight", widget().getHeight());
        facts.addProperty("wheelBefore", scrollBefore);
        double x = widget().getX() + 10, y = widget().getY() + 10;
        check(
            "actual root wheel handled inside multiline input",
            workflow.screen().mouseScrolled(x, y, 0, -2));
        next(13);
      }
      case 13 -> {
        if (!painted()) return false;
        facts.addProperty("wheelAfter", scroll().reformProbe$scroll());
        check(
            "native child scroll changes without text or owner edit",
            scroll().reformProbe$scroll() > scrollBefore
                && state().raw().equals(OVERFLOW)
                && editor.view().snapshot().orElseThrow().version() == versionBeforeScroll);
        check(
            "wheel scroll preserves directed text selection",
            state().caret() == caretBeforeScroll && state().anchor() == anchorBeforeScroll);
        int barLeft = NativeClientProbe.scrollbarX(widget());
        facts.addProperty("nativeScrollbarLeft", barLeft);
        facts.addProperty("nativeScrollbarWidth", widget().scrollbarWidth());
        facts.addProperty("admittedInputLeft", widget().getX());
        facts.addProperty("admittedInputRight", widget().getX() + widget().getWidth());
        check(
            "whole native scrollbar is inside admitted input",
            barLeft >= widget().getX()
                && barLeft + widget().scrollbarWidth() <= widget().getX() + widget().getWidth());
        double x = barLeft + widget().scrollbarWidth() / 2.0;
        double y = widget().getY() + 3;
        check("native scrollbar lies within admitted hit bounds", widget().isMouseOver(x, y));
        check(
            "actual root scrollbar press is handled",
            NativeClientProbe.pointerDown(workflow.screen(), x, y));
        check("native scrollbar capture entered", scroll().reformProbe$dragging());
        scrollBefore = scroll().reformProbe$scroll();
        check(
            "actual root scrollbar drag is handled",
            NativeClientProbe.drag(workflow.screen(), x, y + 20, 0, 20));
        NativeClientProbe.pointerUp(workflow.screen(), x, y + 20);
        facts.addProperty("thumbBefore", scrollBefore);
        facts.addProperty("thumbAfter", scroll().reformProbe$scroll());
        check(
            "native scrollbar drag scrolls and releases without owner edit",
            scroll().reformProbe$scroll() > scrollBefore
                && !scroll().reformProbe$dragging()
                && state().raw().equals(OVERFLOW)
                && editor.view().snapshot().orElseThrow().version() == versionBeforeScroll);
        check("scrolling keeps actual source unchanged", Arrays.equals(source, source()));
        check(
            "scrollbar gesture preserves directed text selection",
            state().caret() == caretBeforeScroll && state().anchor() == anchorBeforeScroll);
        stage = 90;
        driver.capture("multiline-scroll.png", () -> next(142));
      }
      case 142 -> {
        scrollAtResize = scroll().reformProbe$scroll();
        inputAtScroll = widget();
        widthAtScroll = widget().getWidth();
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(143);
      }
      case 143 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("scrolledResizeBefore", scrollAtResize);
        facts.addProperty("scrolledResizeAfter", scroll().reformProbe$scroll());
        facts.addProperty("sameScrolledInput", widget() == inputAtScroll);
        facts.addProperty("scrolledResizeWidthBefore", widthAtScroll);
        facts.addProperty("scrolledResizeWidthAfter", widget().getWidth());
        check(
            "same native multiline input survives scrolled resize",
            widget() == inputAtScroll && widget().getWidth() != widthAtScroll);
        check(
            "scrolled resize retains directed text and owner",
            state().raw().equals(OVERFLOW)
                && state().caret() == caretBeforeScroll
                && state().anchor() == anchorBeforeScroll
                && editor.view().snapshot().orElseThrow().version() == versionBeforeScroll
                && Arrays.equals(source, source()));
        check(
            "scrolled resize retains native vertical offset",
            Math.abs(scrollAtResize - scroll().reformProbe$scroll()) < 0.01);
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        next(144);
      }
      case 144 -> {
        if (editor.busy() || !painted()) return false;
        facts.addProperty("returnScrollOffset", scroll().reformProbe$scroll());
        facts.addProperty("returnSameInput", widget() == inputAtScroll);
        facts.addProperty("returnInputWidth", widget().getWidth());
        facts.addProperty("returnInputHeight", widget().getHeight());
        facts.addProperty("returnContentHeight", widget().getInnerHeight());
        facts.addProperty("returnCaret", state().caret());
        facts.addProperty("returnAnchor", state().anchor());
        facts.addProperty("returnRaw", state().raw());
        facts.addProperty("returnOwnerVersion", editor.view().snapshot().orElseThrow().version());
        check(
            "return resize retains the same scrolled input",
            widget() == inputAtScroll
                && Math.abs(scrollAtResize - scroll().reformProbe$scroll()) < 0.01);
        next(14);
      }
      case 14 -> {
        if (!painted()) return false;
        check("multiline input is current before native Tab", widget().isFocused());
        boolean handled = NativeClientProbe.key(workflow.screen(), "key.keyboard.tab", true);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.tab", false);
        facts.addProperty("tabHandled", handled);
        next(141);
      }
      case 141 -> {
        if (!painted()) return false;
        check(
            "native Tab leaves input without changing text or owner",
            !widget().isFocused()
                && state().raw().equals(OVERFLOW)
                && editor.view().snapshot().orElseThrow().version() == versionBeforeScroll
                && Arrays.equals(source, source()));
        check(
            "explicit save value admitted",
            !(replace(reopened ? "platform" : RAW, 0, 0) instanceof UiActionResult.Refused));
        next(15);
      }
      case 15 -> {
        if (editor.busy() || !painted()) return false;
        check("complete multiline candidate ready for explicit owner Save", editor.canSubmit());
        save =
            editor
                .actions()
                .save(design.inherent.reform.operation.OperationDescriptor.EntryPoint.GUI);
        next(16);
      }
      case 16 -> {
        if (!save.snapshot().terminal() || editor.busy() || !painted()) return false;
        var receipt = save.snapshot().result().orElseThrow().receipt().orElseThrow();
        String expected = reopened ? "platform" : RAW;
        var value =
            editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
        check(
            "actual owner confirms saved exact text and unchanged sibling",
            receipt.persistence() == design.inherent.reform.owner.CommitReceipt.Persistence.SAVED
                && value.label().equals(expected)
                && value.distance() == 7
                && !editor.dirty());
        var saved =
            com.google.gson.JsonParser.parseString(
                    new String(source(), java.nio.charset.StandardCharsets.UTF_8))
                .getAsJsonObject();
        check(
            "existing native JSON envelope is preserved",
            saved.keySet().equals(java.util.Set.of("schemaVersion", "values"))
                && saved.get("schemaVersion").getAsInt() == 1);
        var values = saved.getAsJsonObject("values");
        check(
            "native JSON owner roundtrips exact line endings and Unicode",
            values.get("label").getAsString().equals(expected)
                && values.get("distance").getAsInt() == 7);
        facts.addProperty("savedLabel", expected);
        facts.addProperty("persistence", receipt.persistence().toString());
        facts.addProperty("application", receipt.application().toString());
        input.close();
        scope.close();
        observationOwner.close();
        var retired = widget();
        workflow.close();
        ((NativeMultilineAccess) retired).reform$resized();
        check("retired native geometry callback is inert", retired.getValue().isEmpty());
        check(
            "retired native text key is inert",
            !NativeClientProbe.key(retired, "key.keyboard.enter", true)
                && retired.getValue().isEmpty());
        check(
            "retired native text is released and disabled",
            !retired.active && !retired.visible && retired.getValue().isEmpty());
        check("only explicit Save changed source", !Arrays.equals(source, source()));
        NativeScreens.open(client, parent);
        next(11);
      }
      case 11 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown multiline stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", stage == 11 ? "PASS" : "INCOMPLETE");
    value.addProperty("stage", stage);
    value.add("checks", checks.deepCopy());
    value.add("facts", facts.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "multiline stage=" + stage;
  }

  public void close() {
    if (input != null) input.close();
    if (scope != null) scope.close();
    if (observationOwner != null) observationOwner.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
