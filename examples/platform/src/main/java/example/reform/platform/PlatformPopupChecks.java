package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.storage.StorageBinding;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Packaged public-API modal journeys; fixture callbacks are not physical OS input or audio proof.
 */
final class PlatformPopupChecks implements PlatformFormProbe.Scene {
  private static final Schema<PlatformData.Values> SETTINGS =
      PlatformData.definition("popup_preferences");
  private static ClientPreferences<PlatformData.Values> registered;

  static void register(ClientRegistration registration) {
    registered = ClientReform.using(registration).preferences(SETTINGS);
  }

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
  private final ManagedScreens screens;
  private final ClientPreferences<PlatformData.Values> preferences;
  private final Path settingsPath;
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
  private OwnerContext borrowedOwner;
  private PlatformPopupBorrowedScreen borrowed;
  private SubjectForms.Form<String> borrowedSubject;
  private int borrowedEffects, borrowedBodies;
  private boolean geometryReadable = true;
  private UiDisclosure geometryDisclosure;
  private PopupAnchor cachedAnchor;
  private PopupHandle cachedPopup;
  private ClientEditingWorkflow workflow;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private ClientEditor<PlatformData.Values> settingsEditor;
  private ManagedScreen settingsHost;
  private PopupHandle settingsPopup;
  private String sourceBefore;
  private int distanceBefore;
  private int settingsAuthors;
  private boolean closeAliasReady, closeAliasInvoked;
  private String canonicalInput;
  private boolean canonicalValid, canonicalCanSubmit, canonicalSourceUnchanged;
  private ManagedScreen edgeHost;
  private UiScope edgeScope;
  private SubjectForms.Form<String> edgeSubject;
  private final List<PopupHandle> budgetLayers = new ArrayList<>();
  private int budgetBodies, edgeBaseline, originalScale;
  private PopupHandle scaled;
  private EditBox scaleInput;
  private Button edgeRetired;
  private String scaleSelection;

  private PlatformPopupChecks(ClientRegistration registration, PlatformFormProbe.Driver driver) {
    this.driver = driver;
    originalScale = client.options.guiScale().get();
    screens = ClientReform.using(registration).screens();
    preferences = Objects.requireNonNull(registered, "Register preferences at mod startup");
    settingsPath =
        StorageBinding.newJson(registration.configurationDirectory(), SETTINGS.id()).path();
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
        originalWidth = client.getWindow().getScreenWidth();
        originalHeight = client.getWindow().getScreenHeight();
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
        borrowedOwner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native owner thread required");
                },
                OwnerContext.Limits.STANDARD);
        borrowed =
            new PlatformPopupBorrowedScreen(
                parent,
                ClientViewContext.borrow(borrowedOwner),
                scope -> {
                  borrowedSubject =
                      SubjectForms.of(
                          scope,
                          DocumentId.parse("example:borrowed_popup_subject"),
                          ValueTypes.text(64),
                          "borrowed",
                          ui ->
                              ui.text(
                                      "name",
                                      ValueTypes.text(64),
                                      new UiLens<>(value -> value, (before, value) -> value))
                                  .label(text("Borrowed name")));
                  return Views.text(
                      "accepted",
                      text("Original borrowed subject"),
                      UiText.from(borrowedSubject.value(), Component::literal));
                },
                popup -> {
                  borrowedBodies++;
                  return borrowedSubject.content();
                },
                () -> borrowedEffects++);
        NativeScreens.open(client, borrowed);
        next(24);
      }
      case 24 -> {
        check(
            "borrowed host authors one real document-free root",
            borrowed.authors == 1 && borrowedOwner.isOpen());
        check(
            "borrowed trigger participates in actual native focus",
            focus(borrowed, button(borrowed, "Borrowed popover")));
        NativeClientProbe.key(borrowed, "key.keyboard.enter", true);
        NativeClientProbe.key(borrowed, "key.keyboard.enter", true);
        NativeClientProbe.character(borrowed, 'x');
        next(25);
      }
      case 25 -> {
        check(
            "opening key repeats enter only one borrowed popup body",
            borrowedBodies == 1 && borrowed.last.state() == PopupHandle.State.ACTIVE);
        check(
            "opening character tail does not edit the active buffer",
            input(borrowed, "Borrowed name").getValue().equals("borrowed"));
        NativeClientProbe.key(borrowed, "key.keyboard.enter", false);
        NativeClientProbe.press(borrowed.foreign);
        check("borrowed foreign callbacks retain explicit modal admission", borrowedEffects == 0);
        var foreign = borrowed.foreign;
        NativeClientProbe.pointerDown(borrowed, foreign.getX() + 2, foreign.getY() + 2);
        NativeClientProbe.pointerUp(borrowed, foreign.getX() + 2, foreign.getY() + 2);
        next(26);
      }
      case 26 -> {
        check(
            "outside dismissal consumes the foreign background press and release",
            borrowed.last.state() == PopupHandle.State.CLOSED && borrowedEffects == 0);
        click(borrowed, borrowed.foreign);
        check("fresh native foreign control remains usable after dismissal", borrowedEffects == 1);
        borrowed.last =
            borrowed.popups.show(
                Component.literal("Borrowed dialog"),
                popup -> borrowedSubject.content(),
                PopupOptions.dialog());
        next(27);
      }
      case 27 -> {
        replace(borrowed, input(borrowed, "Borrowed name"), "pending raw");
        NativeClientProbe.key(borrowed, "key.keyboard.escape", true);
        NativeClientProbe.key(borrowed, "key.keyboard.escape", false);
        next(28);
      }
      case 28 -> {
        check(
            "first Escape discards only the actual local text proposal",
            borrowed.last.state() == PopupHandle.State.ACTIVE
                && borrowedSubject.value().snapshot().value().equals("borrowed")
                && input(borrowed, "Borrowed name").getValue().equals("borrowed"));
        stage = 99;
        driver.capture("popup-borrowed.png", () -> next(29));
      }
      case 29 -> {
        NativeClientProbe.key(borrowed, "key.keyboard.escape", true);
        NativeClientProbe.key(borrowed, "key.keyboard.escape", false);
        next(30);
      }
      case 30 -> {
        check(
            "unhandled Escape closes only the borrowed dialog",
            borrowed.last.state() == PopupHandle.State.CLOSED
                && NativeScreens.current(client) == borrowed
                && borrowedOwner.isOpen());
        geometryDisclosure =
            UiDisclosure.capture(
                () -> {
                  if (!geometryReadable)
                    throw new PolicyRefusal(
                        "example.geometry_denied", "This cached geometry is unavailable.");
                });
        var foreign = borrowed.foreign;
        var geometry =
            Optional.of(
                new PopupLayout.Anchor(
                    new FormGeometry.Placement(
                        foreign.getX(), foreign.getY(), foreign.getWidth(), foreign.getHeight()),
                    Optional.of(
                        new FormGeometry.Placement(0, 0, borrowed.width, borrowed.height))));
        var geometryKey =
            new UiReadKey<Optional<PopupLayout.Anchor>>(
                DocumentId.parse("example:cached_popup_geometry"),
                SnapshotPolicy.immutable(),
                new SnapshotContext.Limits(8, 64),
                128,
                value -> value.isEmpty() ? 1 : 96);
        var observedGeometry =
            borrowed
                .mount
                .scope()
                .observe(
                    geometryKey,
                    new UiRead<Optional<PopupLayout.Anchor>>() {
                      public UiObservation<Optional<PopupLayout.Anchor>> snapshot() {
                        return new UiObservation.Available<>(geometryKey.capture(geometry), 1);
                      }

                      public UiDisclosure disclosure() {
                        return geometryDisclosure;
                      }
                    });
        cachedAnchor = PopupAnchor.cached(borrowed.mount, observedGeometry);
        // Keep cached-source declaration separate from the following opening action.
        next(301);
      }
      case 301 -> {
        cachedPopup =
            borrowed.popups.show(
                Component.literal("Private cached anchor"),
                popup ->
                    Views.text(
                        "private",
                        text("Cached caller geometry"),
                        text("No source polling occurs during paint.")),
                PopupOptions.popover(cachedAnchor));
        next(31);
      }
      case 31 -> {
        check(
            "cached foreign GUI geometry places an actual popover",
            cachedPopup.state() == PopupHandle.State.ACTIVE);
        geometryReadable = false;
        check(
            "READ withdrawal immediately hides popup traversal and narration",
            borrowed.popups.children().isEmpty()
                && borrowed.popups.narrationMessage().getString().isEmpty());
        next(32);
      }
      case 32 -> {
        check(
            "cached anchor READ loss retires outside rendering",
            cachedPopup.state() == PopupHandle.State.CLOSED
                && cachedPopup.closeReason().orElseThrow() == PopupCloseReason.ANCHOR_LOST);
        borrowed.last =
            borrowed.popups.show(
                Component.literal("Final live layer"),
                popup ->
                    Views.column(
                        "final",
                        Views.text(
                            "purpose",
                            text("Final closure"),
                            text("The caller still owns the borrowed context.")),
                        Views.action(
                            "alias", Component.literal("Done in body"), popup.closeCommand())),
                PopupOptions.dialog());
        next(33);
      }
      case 33 -> {
        closeAliasReady = button(borrowed, "Done in body").active;
        if (closeAliasReady) {
          click(borrowed, button(borrowed, "Done in body"));
          closeAliasInvoked = true;
        } else {
          // Keep independent diagnostics running; the final gate still fails on this result.
          borrowed.last.close();
        }
        next(330);
      }
      case 330 -> {
        if (closeAliasInvoked)
          check(
              "body Close command enters the original guarded handle",
              borrowed.last.state() == PopupHandle.State.CLOSED
                  && borrowed.last.closeReason().orElseThrow() == PopupCloseReason.CLOSE_ACTION);
        borrowed.last =
            borrowed.popups.show(
                Component.literal("Final live layer"),
                popup ->
                    Views.text(
                        "final",
                        text("Final closure"),
                        text("Closing the root retires this active layer.")),
                PopupOptions.dialog());
        next(331);
      }
      case 331 -> {
        borrowed.close();
        check(
            "final borrowed mount closure retires layers without closing its owner",
            borrowed.last.state() == PopupHandle.State.CLOSED
                && borrowed.last.closeReason().orElseThrow() == PopupCloseReason.HOST_CLOSED
                && borrowedOwner.isOpen());
        NativeScreens.open(client, parent);
        borrowedOwner.close();
        var spec =
            FormSpec.forSchema(SETTINGS)
                .title(Component.literal("Popup preferences"))
                .section(
                    "settings",
                    Component.literal("Settings"),
                    FieldViews.number(SETTINGS.field("distance", Integer.class))
                        .label(Component.literal("Popup distance")))
                .build();
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Original preferences owner"),
                List.of(preferences.form(spec)));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(SETTINGS.id()))
                .completion()
                .toCompletableFuture();
        next(34);
      }
      case 34 -> {
        if (!navigation.isDone()) return false;
        settingsEditor = workflow.editor(SETTINGS);
        if (settingsEditor.busy() || settingsEditor.view().snapshot().isEmpty()) return false;
        sourceBefore = Files.exists(settingsPath) ? Files.readString(settingsPath) : null;
        distanceBefore = draftDistance();
        settingsHost =
            screens.create(
                workflow.screen(),
                Component.literal("Original field controls"),
                scope -> {
                  settingsAuthors++;
                  return Views.column(
                      "settings-root",
                      Views.text(
                          "purpose",
                          text("Retained preferences"),
                          text("This auxiliary page borrows the original field and save path.")),
                      Views.action(
                          "open",
                          Component.literal("Edit in dialog"),
                          action(
                              scope,
                              () ->
                                  settingsPopup =
                                      settingsHost
                                          .popups()
                                          .show(
                                              Component.literal("Edit distance"),
                                              PopupBody.field(
                                                  settingsEditor,
                                                  SETTINGS.field("distance", Integer.class)),
                                              PopupOptions.dialog().withPreferredSize(360, 200)))));
                });
        settingsEditor.openAuxiliary(settingsHost.screen());
        next(35);
      }
      case 35 -> {
        check(
            "canonical fields borrow the retained editor through its declared auxiliary entry",
            NativeScreens.current(client) == settingsHost.screen()
                && settingsEditor == workflow.editor(SETTINGS)
                && settingsAuthors == 1);
        click(settingsHost.screen(), button(settingsHost.screen(), "Edit in dialog"));
        next(36);
      }
      case 36 -> {
        replace(settingsHost.screen(), input(settingsHost.screen(), "Popup distance"), "1e-");
        NativeClientProbe.key(settingsHost.screen(), "key.keyboard.enter", true);
        NativeClientProbe.key(settingsHost.screen(), "key.keyboard.enter", false);
        next(37);
      }
      case 37 -> {
        canonicalInput = input(settingsHost.screen(), "Popup distance").getValue();
        canonicalValid = settingsEditor.view().validation().valid();
        canonicalCanSubmit = settingsEditor.canSubmit();
        canonicalSourceUnchanged = sameSettingsSource();
        check(
            "canonical popup field retains invalid raw input and blocks the original Save",
            input(settingsHost.screen(), "Popup distance").getValue().equals("1e-")
                && !settingsEditor.view().validation().valid()
                && !settingsEditor.canSubmit()
                && sameSettingsSource());
        replace(
            settingsHost.screen(),
            input(settingsHost.screen(), "Popup distance"),
            distanceBefore == 31 ? "32" : "31");
        NativeClientProbe.key(settingsHost.screen(), "key.keyboard.enter", true);
        NativeClientProbe.key(settingsHost.screen(), "key.keyboard.enter", false);
        next(38);
      }
      case 38 -> {
        check(
            "canonical popup edits the one original draft without persistence",
            draftDistance() == (distanceBefore == 31 ? 32 : 31)
                && settingsEditor.dirty()
                && sameSettingsSource());
        check(
            "accepted canonical input clears its stale native error feedback",
            NativeClientProbe.tooltipAbsent(input(settingsHost.screen(), "Popup distance")));
        stage = 99;
        driver.capture("popup-canonical-field.png", () -> next(39));
      }
      case 39 -> {
        click(settingsHost.screen(), button(settingsHost.screen(), "Close"));
        next(40);
      }
      case 40 -> {
        check(
            "popup dismissal keeps the original editor history and source untouched",
            settingsPopup.state() == PopupHandle.State.CLOSED
                && settingsEditor == workflow.editor(SETTINGS)
                && settingsEditor.dirty()
                && sameSettingsSource());
        settingsHost.back();
        next(41);
      }
      case 41 -> {
        check(
            "auxiliary return restores the original settings owner and its edited draft",
            NativeScreens.current(client) == workflow.screen()
                && settingsEditor == workflow.editor(SETTINGS)
                && draftDistance() == (distanceBefore == 31 ? 32 : 31)
                && sameSettingsSource());
        check(
            "body Close alias becomes natively available after layer activation",
            closeAliasReady && closeAliasInvoked);
        workflow.close();
        NativeScreens.open(client, parent);
        edgeHost =
            screens.create(
                parent,
                Component.literal("Host limits and scale"),
                scope -> {
                  edgeScope = scope;
                  edgeSubject =
                      SubjectForms.of(
                          scope,
                          DocumentId.parse("example:scaled_popup"),
                          ValueTypes.text(64),
                          "scale seed",
                          ui ->
                              ui.text(
                                      "value",
                                      ValueTypes.text(64),
                                      new UiLens<>(value -> value, (before, value) -> value))
                                  .label(text("Scaled input")));
                  return Views.text(
                      "purpose", text("Visible parent"), text("One bounded presentation root"));
                });
        edgeHost.open();
        next(42);
      }
      case 42 -> {
        var before = edgeScope.usage();
        boolean budgetRefused = false;
        try {
          edgeHost
              .popups()
              .show(
                  Component.literal("Excess state"),
                  popup -> {
                    for (int i = 0; i <= UiLimits.STANDARD.maximumStates(); i++)
                      popup.scope().local("excess-" + i, ValueTypes.bool(), false);
                    throw new AssertionError("Over-budget state admitted");
                  },
                  PopupOptions.dialog());
        } catch (PolicyRefusal expected) {
          budgetRefused =
              expected.report().issues().stream()
                  .anyMatch(issue -> issue.code().equals("ui.budget_exceeded"));
        }
        check(
            "popup state charges the original root budget and failed admission releases its child",
            budgetRefused
                && edgeScope.usage().equals(before)
                && !edgeHost.popups().hasModalLayer());
        edgeBaseline = edgeScope.usage().scopes();
        next(43);
      }
      case 43 -> {
        if (!budgetLayers.isEmpty() && budgetLayers.getLast().state() != PopupHandle.State.ACTIVE)
          return false;
        if (budgetLayers.size() < 8) {
          budgetLayers.add(
              edgeHost
                  .popups()
                  .show(
                      Component.literal("Layer " + (budgetLayers.size() + 1)),
                      popup -> {
                        budgetBodies++;
                        return Views.text("text", text("Layer"), text("Bounded original root"));
                      },
                      PopupOptions.dialog()));
          next(43);
        } else {
          var usage = edgeScope.usage();
          boolean refused = false;
          try {
            edgeHost
                .popups()
                .show(
                    Component.literal("Ninth layer"),
                    popup -> {
                      throw new AssertionError("Over-limit factory entered");
                    },
                    PopupOptions.dialog());
          } catch (PolicyRefusal expected) {
            refused = true;
          }
          check(
              "eight layers share one root and the ninth refuses before construction",
              refused
                  && budgetBodies == 8
                  && edgeScope.usage().equals(usage)
                  && budgetLayers.getLast().state() == PopupHandle.State.ACTIVE);
          budgetLayers.getFirst().close();
          next(44);
        }
      }
      case 44 -> {
        check(
            "closing an ancestor retires every descendant and releases aggregate scopes",
            budgetLayers.stream().allMatch(layer -> layer.state() == PopupHandle.State.CLOSED)
                && edgeScope.usage().scopes() == edgeBaseline);
        scaled =
            edgeHost
                .popups()
                .show(
                    Component.literal("A long translated title wraps while Close stays reachable"),
                    popup ->
                        Views.column(
                            "scale",
                            edgeSubject.content(),
                            Views.text(
                                "help",
                                text("Input and selection"),
                                text(
                                    "A larger GUI scale changes available space. The same value, raw input, caret, and selection remain owned by this subject."))),
                    PopupOptions.dialog()
                        .withPreferredSize(480, 360)
                        .withDismissOnOutsideClick(true));
        next(45);
      }
      case 45 -> {
        scaleInput = input(edgeHost.screen(), "Scaled input");
        replace(edgeHost.screen(), scaleInput, "scale retained");
        scaleInput.setCursorPosition(1);
        scaleInput.setHighlightPos(5);
        scaleSelection = scaleInput.getHighlighted();
        client.options.guiScale().set(3);
        NativeClientProbe.resize(client, 960, 640);
        NativeClientProbe.reflow(client);
        next(46);
      }
      case 46 -> {
        var actual = input(edgeHost.screen(), "Scaled input");
        var close = button(edgeHost.screen(), "Close");
        check(
            "GUI scale retains the original buffer caret selection and reachable Close",
            actual == scaleInput
                && actual.getValue().equals("scale retained")
                && actual.getCursorPosition() == 1
                && actual.getHighlighted().equals(scaleSelection)
                && close.getX() >= 0
                && close.getY() >= 0
                && close.getRight() <= edgeHost.screen().width
                && close.getBottom() <= edgeHost.screen().height
                && scaled.state() == PopupHandle.State.ACTIVE
                && edgeSubject.value().snapshot().value().equals("scale seed"));
        stage = 99;
        driver.capture("popup-scaled.png", () -> next(47));
      }
      case 47 -> {
        var actual = input(edgeHost.screen(), "Scaled input");
        check(
            "inner text press admits actual native pointer capture",
            NativeClientProbe.pointerDown(edgeHost.screen(), actual.getX() + 8, actual.getY() + 8)
                && edgeHost.popups().isDragging());
        NativeClientProbe.drag(edgeHost.screen(), 1, 1, -8, -8);
        NativeClientProbe.pointerUp(edgeHost.screen(), 1, 1);
        next(48);
      }
      case 48 -> {
        check(
            "release outside a captured inner drag is not an outside dismissal press",
            scaled.state() == PopupHandle.State.ACTIVE);
        edgeRetired = button(edgeHost.screen(), "Close");
        edgeHost.close();
        NativeScreens.open(client, parent);
        next(49);
      }
      case 49 -> {
        NativeClientProbe.press(edgeRetired);
        check(
            "active host closure finally retires its layers and old native callbacks",
            !edgeHost.isOpen()
                && !edgeScope.isOpen()
                && scaled.state() == PopupHandle.State.CLOSED
                && scaled.closeReason().orElseThrow() == PopupCloseReason.HOST_CLOSED);
        client.options.guiScale().set(originalScale);
        NativeScreens.open(client, parent);
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        NativeClientProbe.reflow(client);
        complete = true;
        stage = 50;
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

  private int draftDistance() {
    var json =
        settingsEditor
            .view()
            .snapshot()
            .orElseThrow()
            .inspect()
            .candidate()
            .orElseThrow()
            .authoredJson();
    return JsonParser.parseString(json).getAsJsonObject().get("distance").getAsInt();
  }

  private boolean sameSettingsSource() throws Exception {
    return Objects.equals(
        sourceBefore, Files.exists(settingsPath) ? Files.readString(settingsPath) : null);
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
    report.addProperty("borrowedBodies", borrowedBodies);
    report.addProperty("borrowedEffects", borrowedEffects);
    report.addProperty("settingsAuthors", settingsAuthors);
    report.addProperty("canonicalInput", canonicalInput);
    report.addProperty("canonicalValid", canonicalValid);
    report.addProperty("canonicalCanSubmit", canonicalCanSubmit);
    report.addProperty("canonicalSourceUnchanged", canonicalSourceUnchanged);
    report.addProperty("closeAliasReady", closeAliasReady);
    report.addProperty("closeAliasInvoked", closeAliasInvoked);
    report.add("checks", checks);
    report.add("observations", observations);
    return report;
  }

  public void close() {
    if (edgeHost != null) {
      if (NativeScreens.current(client) == edgeHost.screen()) NativeScreens.open(client, parent);
      if (edgeHost.isOpen()) edgeHost.close();
    }
    client.options.guiScale().set(originalScale);
    if (settingsHost != null && settingsHost.isOpen()) settingsHost.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (borrowed != null) {
      if (NativeScreens.current(client) == borrowed) NativeScreens.open(client, parent);
      borrowed.close();
    }
    if (borrowedOwner != null && borrowedOwner.isOpen()) borrowedOwner.close();
    if (NativeScreens.current(client) == screen()) NativeScreens.open(client, parent);
    if (host.isOpen()) host.close();
    if (originalWidth > 0 && originalHeight > 0)
      NativeClientProbe.resize(client, originalWidth, originalHeight);
  }
}
