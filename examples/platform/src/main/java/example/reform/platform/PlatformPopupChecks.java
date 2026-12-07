package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Packaged public-API modal journeys; fixture callbacks are not physical OS input or audio proof.
 */
final class PlatformPopupChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "POPUPS", driver -> new PlatformPopupChecks(registration, driver));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonArray observations = new JsonArray();
  private ManagedScreen host;
  private SubjectForms.Form<String> subject;
  private UiScope rootScope, branch;
  private UiLocal<Boolean> ready, anchorVisible;
  private PopupAnchor anchor, innerAnchor;
  private PopupHandle main, nested, anchored, guarded, scoped;
  private Button originalAction, retiredAction, oldClose;
  private int stage, rootAuthors, bodyAuthors, effects, cleanupAttempts, guardCalls;
  private int originalWidth, originalHeight, baselineScopes;
  private long frame;
  private boolean throwGuard, complete;

  private PlatformPopupChecks(ClientRegistration registration, PlatformFormProbe.Driver driver) {
    this.driver = driver;
    host =
        ClientReform.using(registration)
            .screens()
            .create(
                parent,
                Component.literal("Popup host"),
                scope -> {
                  rootAuthors++;
                  rootScope = scope;
                  ready = scope.local("ready", ValueTypes.bool(), true);
                  anchorVisible = scope.local("anchor-visible", ValueTypes.bool(), true);
                  subject =
                      SubjectForms.of(
                          scope,
                          DocumentId.parse("example:popup_subject"),
                          ValueTypes.text(64),
                          "seed",
                          ui ->
                              ui.text(
                                      "name",
                                      ValueTypes.text(64),
                                      new UiLens<>(value -> value, (before, value) -> value))
                                  .label(text("Name")));
                  anchor = PopupAnchor.create(scope);
                  return Views.column(
                      "body",
                      Views.text(
                          "purpose",
                          text("One retained subject"),
                          text("Background remains visible. Dismissal does not save or reset it.")),
                      Views.text(
                          "value",
                          text("Accepted"),
                          UiText.from(subject.value(), Component::literal)),
                      Views.action(
                          "background",
                          Component.literal("Background action"),
                          action(scope, () -> effects++)),
                      Views.action(
                          "open", Component.literal("Open dialog"), action(scope, this::openMain)),
                      Views.show(
                          "anchor-visible",
                          anchorVisible,
                          active ->
                              Views.anchor(
                                  "trigger",
                                  anchor,
                                  Views.action(
                                      "popover",
                                      Component.literal("Open popover"),
                                      action(
                                          active,
                                          () ->
                                              anchored =
                                                  host.popups()
                                                      .show(
                                                          Component.literal("Anchored controls"),
                                                          popup -> content(popup, false),
                                                          PopupOptions.popover(anchor)
                                                              .withPreferredSize(280, 180))))),
                          hidden ->
                              Views.text(
                                  "hidden",
                                  text("Anchor removed"),
                                  text("Its old capability cannot retarget a replacement."))));
                });
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static UiCommand<Void> action(UiScope scope, Runnable work) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        scope.requireCurrent();
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        scope.requireCurrent();
        work.run();
        return new UiActionResult.Applied();
      }
    };
  }

  private PopupDismissGuard guard() {
    return new PopupDismissGuard() {
      public List<UiRead<?>> dependencies() {
        return List.of(ready);
      }

      public UiAvailability availability(PopupCloseReason reason) {
        guardCalls++;
        if (throwGuard) throw new IllegalStateException("Fixture dismissal check failed");
        return ready.snapshot().value()
            ? UiAvailability.READY
            : UiAvailability.blocked("example.not_ready", "Finish the local check before closing.");
      }
    };
  }

  private ViewSpec content(PopupContext popup, boolean withNested) {
    bodyAuthors++;
    var scope = popup.scope();
    var rows = new ArrayList<ViewSpec>();
    rows.add(subject.content());
    rows.add(
        Views.action(
            "change", Component.literal("Change subject"), action(scope, () -> effects++)));
    if (withNested) {
      innerAnchor = PopupAnchor.create(scope);
      rows.add(
          Views.anchor(
              "nested-anchor",
              innerAnchor,
              Views.action(
                  "nested",
                  Component.literal("Open nested"),
                  action(
                      scope,
                      () ->
                          nested =
                              host.popups()
                                  .show(
                                      Component.literal("Nested options"),
                                      next -> {
                                        bodyAuthors++;
                                        return Views.action(
                                            "nested-effect",
                                            Component.literal("Nested action"),
                                            action(next.scope(), () -> effects++));
                                      },
                                      PopupOptions.popover(innerAnchor)
                                          .withPreferredSize(220, 150))))));
    }
    return Views.column("controls", rows);
  }

  private void openMain() {
    main =
        host.popups()
            .show(
                Component.literal("Edit local subject"),
                popup -> content(popup, true),
                PopupOptions.dialog().withPreferredSize(350, 270).withDismissGuard(guard()));
    check(
        "construction leaves the current dispatch intact and layer pending",
        main.state() == PopupHandle.State.PENDING);
    boolean refused = false;
    try {
      host.popups()
          .show(
              Component.literal("Not admitted"),
              ignored -> {
                throw new AssertionError("Pending factory entered");
              },
              PopupOptions.dialog());
    } catch (PolicyRefusal expected) {
      refused = true;
    }
    check("pending admission refuses before another body factory", refused);
  }

  private void check(String name, boolean value) {
    if (!value) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private Screen screen() {
    return host.screen();
  }

  private void key(String name) {
    NativeClientProbe.key(screen(), "key.keyboard." + name, true);
    NativeClientProbe.key(screen(), "key.keyboard." + name, false);
  }

  private void observe(String name) {
    var row = new JsonObject();
    row.addProperty("phase", name);
    row.addProperty("authors", bodyAuthors);
    row.addProperty("rootAuthors", rootAuthors);
    row.addProperty("effects", effects);
    row.addProperty("subject", subject.value().snapshot().value());
    row.addProperty("width", screen().width);
    row.addProperty("height", screen().height);
    row.addProperty("state", main == null ? "none" : main.state().name());
    observations.add(row);
  }

  private void capture(String name, int next) {
    stage = 99;
    driver.capture(name, () -> next(next));
  }

  private ClientUiMount rootMount() {
    return screen().children().stream()
        .filter(ClientUiMount.class::isInstance)
        .map(ClientUiMount.class::cast)
        .findFirst()
        .orElseThrow();
  }

  public boolean tick() throws Exception {
    if (stage > 0 && stage != 99 && PlatformFrameObservations.sequence() - frame < 4) return false;
    switch (stage) {
      case 0 -> {
        originalWidth = client.getWindow().getWidth();
        originalHeight = client.getWindow().getHeight();
        boolean before = false;
        try {
          host.popups();
        } catch (PolicyRefusal expected) {
          before = true;
        }
        check("uninitialized managed host refuses popup acquisition", before);
        host.open();
        next(1);
      }
      case 1 -> {
        check("full page retains its original body factory", rootAuthors == 1);
        baselineScopes = rootScope.usage().scopes();
        originalAction = button(screen(), "Background action");
        click(screen(), button(screen(), "Open dialog"));
        next(2);
      }
      case 2 -> {
        check(
            "dialog is active inside the same native screen",
            main.state() == PopupHandle.State.ACTIVE && NativeScreens.current(client) == screen());
        check(
            "background native tree is excluded from modal traversal",
            !rootMount().children().iterator().hasNext());
        NativeClientProbe.press(originalAction);
        check("saved background callback cannot act while covered", effects == 0);
        retiredAction = button(screen(), "Change subject");
        replace(screen(), input(screen(), "Name"), "kept");
        key("enter");
        next(3);
      }
      case 3 -> {
        check(
            "popup accepts the original subject without another draft",
            subject.value().snapshot().value().equals("kept"));
        for (int i = 0; i < 9; i++) {
          key("tab");
          check(
              "Tab remains inside the modal native child " + i,
              screen().getFocused() == host.popups());
        }
        oldClose = button(screen(), "Close");
        observe("wide");
        capture("popup-dialog-wide.png", 4);
      }
      case 4 -> {
        focus(screen(), input(screen(), "Name"));
        replace(screen(), input(screen(), "Name"), "raw retained");
        NativeClientProbe.resize(client, 720, 480);
        next(5);
      }
      case 5 -> {
        check(
            "resize keeps body identity and unfinished native text",
            bodyAuthors == 1
                && rootAuthors == 1
                && input(screen(), "Name").getValue().equals("raw retained")
                && subject.value().snapshot().value().equals("kept"));
        observe("narrow");
        capture("popup-dialog-narrow.png", 6);
      }
      case 6 -> {
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        ready.replace(false);
        next(7);
      }
      case 7 -> {
        key("escape");
        next(8);
      }
      case 8 -> {
        check(
            "refused Escape keeps the original layer and persistent local feedback",
            main.state() == PopupHandle.State.ACTIVE
                && host.popups().narrationMessage().getString().contains("Finish the local check"));
        ready.replace(true);
        next(9);
      }
      case 9 -> {
        click(screen(), button(screen(), "Open nested"));
        next(10);
      }
      case 10 -> {
        check(
            "nested popover covers only its live parent",
            main.state() == PopupHandle.State.COVERED
                && nested.state() == PopupHandle.State.ACTIVE);
        NativeClientProbe.press(oldClose);
        NativeClientProbe.press(retiredAction);
        check(
            "covered callbacks never revive authority",
            main.state() == PopupHandle.State.COVERED && effects == 0);
        observe("nested");
        capture("popup-nested.png", 11);
      }
      case 11 -> {
        NativeClientProbe.pointerDown(screen(), 1, 1);
        NativeClientProbe.pointerUp(screen(), 1, 1);
        next(12);
      }
      case 12 -> {
        check(
            "outside press dismisses only the nested popover",
            nested.state() == PopupHandle.State.CLOSED
                && nested.closeReason().orElseThrow() == PopupCloseReason.OUTSIDE_PRESS
                && main.state() == PopupHandle.State.ACTIVE
                && effects == 0);
        var child = new NativeFormScreen(Component.literal("Actual child")) {};
        check(
            "native child handoff is admitted",
            host.openChild(ignored -> child) instanceof UiActionResult.Applied);
        check(
            "native child suspends the whole modal flow",
            host.state() == HostState.SUSPENDED && main.state() == PopupHandle.State.SUSPENDED);
        NativeScreens.open(client, screen());
        next(13);
      }
      case 13 -> {
        check(
            "native return retains the same body and accepted subject",
            main.state() == PopupHandle.State.ACTIVE
                && rootAuthors == 1
                && bodyAuthors == 2
                && subject.value().snapshot().value().equals("kept"));
        click(screen(), button(screen(), "Close"));
        next(14);
      }
      case 14 -> {
        check(
            "Close reports presentation closure without resetting accepted state",
            main.state() == PopupHandle.State.CLOSED
                && main.closeReason().orElseThrow() == PopupCloseReason.CLOSE_ACTION
                && subject.value().snapshot().value().equals("kept"));
        check(
            "dialog and nested retirement restore the unchanged root scope count",
            rootScope.usage().scopes() == baselineScopes);
        NativeClientProbe.press(originalAction);
        NativeClientProbe.press(retiredAction);
        check("old callbacks remain revoked after parent resumes", effects == 0);
        click(screen(), button(screen(), "Background action"));
        check("fresh parent attachment uses the original command", effects == 1);
        click(screen(), button(screen(), "Open popover"));
        next(15);
      }
      case 15 -> {
        check(
            "real measured root anchor opens a popover",
            anchored.state() == PopupHandle.State.ACTIVE);
        observe("anchored");
        capture("popup-anchored.png", 16);
      }
      case 16 -> {
        anchorVisible.replace(false);
        next(17);
      }
      case 17 -> {
        check(
            "retiring a measured node retires its dependent popup",
            anchored.state() == PopupHandle.State.CLOSED
                && anchored.closeReason().orElseThrow() == PopupCloseReason.ANCHOR_LOST);
        boolean refused = false;
        try {
          host.popups()
              .show(
                  Component.literal("Old anchor"),
                  popup -> content(popup, false),
                  PopupOptions.popover(anchor));
        } catch (PolicyRefusal expected) {
          refused = true;
        }
        check("old anchor does not silently retarget a later node", refused);
        // The root's visible branch itself changed from anchor+action to one text node.
        // Compare later popup retirement with this actual surviving root, not the old branch.
        baselineScopes = rootScope.usage().scopes();
        branch = rootScope.child();
        scoped =
            host.popups()
                .show(
                    Component.literal("Branch lifetime"),
                    PopupBody.scoped(branch, popup -> content(popup, false)),
                    PopupOptions.dialog());
        next(18);
      }
      case 18 -> {
        branch.close();
        next(19);
      }
      case 19 -> {
        check(
            "originating branch retirement disposes only its popup",
            scoped.state() == PopupHandle.State.CLOSED && host.isOpen());
        throwGuard = true;
        guarded =
            host.popups()
                .show(
                    Component.literal("Guard failure"),
                    popup -> {
                      popup
                          .scope()
                          .onRetire(
                              () -> {
                                cleanupAttempts++;
                                throw new IllegalStateException("Fixture cleanup failure");
                              });
                      popup.scope().onRetire(() -> cleanupAttempts++);
                      return Views.text(
                          "purpose",
                          text("Guard recovery"),
                          text("A failed check is not permission to dismiss."));
                    },
                    PopupOptions.dialog().withDismissGuard(guard()));
        next(20);
      }
      case 20 -> {
        key("escape");
        next(21);
      }
      case 21 -> {
        check(
            "unexpected guard failure retains its cause and original layer",
            guarded.state() == PopupHandle.State.ACTIVE
                && guarded.failure().isPresent()
                && host.popups().narrationMessage().getString().contains("dismissal check failed"));
        throwGuard = false;
        click(screen(), button(screen(), "Retry close"));
        next(22);
      }
      case 22 -> {
        check(
            "explicit retry can close after the real guard repairs",
            guarded.state() == PopupHandle.State.CLOSED);
        check(
            "all independent retirement hooks run and cleanup failure stays inspectable",
            cleanupAttempts == 2 && !guarded.lifecycleReport().valid());
        check(
            "host still owns one original subject after all layers retire",
            rootAuthors == 1 && subject.value().snapshot().value().equals("kept"));
        observe("closed");
        capture("popup-parent-restored.png", 23);
      }
      case 23 -> {
        var usage = rootScope.usage();
        check(
            "popup retirement releases its aggregate child scopes",
            usage.scopes() == baselineScopes);
        boolean failed = false;
        try {
          host.popups()
              .show(
                  Component.literal("Construction refusal"),
                  popup -> {
                    popup
                        .scope()
                        .local("partial", ValueTypes.text(64), "retained only while admitted");
                    throw new IllegalStateException("Fixture body construction failure");
                  },
                  PopupOptions.dialog());
        } catch (RuntimeException expected) {
          failed = true;
        }
        check(
            "partial construction leaves the original root usable and releases child scopes",
            failed && rootScope.usage().equals(usage) && host.isOpen());
        host.close();
        check(
            "managed host closes its original presentation", !host.isOpen() && !rootScope.isOpen());
        NativeScreens.open(client, parent);
        complete = true;
        stage = 24;
        return true;
      }
      default -> {}
    }
    return false;
  }

  public int tickBudget() {
    return 1600;
  }

  public String diagnostic() {
    return "popup stage=" + stage + " main=" + (main == null ? "none" : main.state());
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", complete ? "PASS" : "RUNNING");
    report.addProperty("stage", stage);
    report.addProperty("rootAuthors", rootAuthors);
    report.addProperty("bodyAuthors", bodyAuthors);
    if (anchored != null) {
      report.addProperty("anchoredState", anchored.state().name());
      report.addProperty("anchoredReason", anchored.closeReason().map(Enum::name).orElse("none"));
    }
    report.addProperty("guardCalls", guardCalls);
    report.add("checks", checks);
    report.add("observations", observations);
    return report;
  }

  public void close() {
    if (NativeScreens.current(client) == screen()) NativeScreens.open(client, parent);
    if (host.isOpen()) host.close();
    if (originalWidth > 0 && originalHeight > 0)
      NativeClientProbe.resize(client, originalWidth, originalHeight);
  }
}
