package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual native managed/borrowed lifecycle, not a parallel host or simulated transition model. */
final class PlatformManagedHostChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "MANAGED_HOSTS",
        driver -> new PlatformManagedHostChecks(registration, driver));
  }

  private static ManagedScreen shutdownHost;
  private static int shutdownAuthors, shutdownRetirements;

  /** Leave a mounted parent suspended under the real shutdown editor; do not close it ourselves. */
  static Screen shutdownParent(ClientRegistration registration) {
    shutdownHost =
        ClientReform.using(registration)
            .screens()
            .create(
                NativeScreens.current(Minecraft.getInstance()),
                Component.literal("Shutdown parent"),
                scope -> {
                  shutdownAuthors++;
                  scope.onRetire(() -> shutdownRetirements++);
                  return Views.text(
                      "shutdown",
                      Component.literal("Managed shutdown witness"),
                      Component.literal("This parent is owned by the client registry."));
                });
    shutdownHost.open();
    return shutdownHost.screen();
  }

  static void shutdownChild(Screen child) {
    var result = shutdownHost.openChild(parent -> child);
    if (!(result instanceof UiActionResult.Applied)
        || shutdownHost.state() != HostState.SUSPENDED
        || shutdownAuthors != 1
        || shutdownRetirements != 0)
      throw new AssertionError("Managed shutdown witness did not retain its mounted parent");
  }

  static boolean stopped(JsonObject report) {
    boolean closed =
        shutdownHost != null && shutdownHost.state() == HostState.CLOSED && !shutdownHost.isOpen();
    boolean retired = shutdownAuthors == 1 && shutdownRetirements == 1;
    report.addProperty("shutdownOwnedHostClosed", closed);
    report.addProperty("shutdownPresentationClosed", retired);
    report.addProperty("shutdownAuthors", shutdownAuthors);
    report.addProperty("shutdownRetirements", shutdownRetirements);
    return closed && retired;
  }

  private static final ValueType<String> TEXT = ValueTypes.text(32);
  private static final ValueType<Integer> COUNT = ValueTypes.integer(0, 100);
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final ManagedScreens screens;
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private ManagedScreen host, foreignHost, failedHost, enteredFailureHost;
  private ManagedScreen redirectingHost, nestedHost;
  private ManagedScreen cleanupHost, budgetHost;
  private CompletableFuture<Boolean> threadCheck;
  private CompletableFuture<Void> resourceReload;
  private boolean wrongThreadRefused, resourceReloaded, budgetRefused, customThemeRetained;
  private int offThreadAuthors, budgetAuthors;
  private final ClientTheme declaredTheme =
      ClientTheme.standard()
          .withStyle(
              ClientTheme.TextRole.LABEL,
              net.minecraft.network.chat.Style.EMPTY.withColor(0x80c0ff));
  private int cleanupAttempts;
  private SubjectForms.Form<String> form;
  private UiLocal<Integer> marker;
  private EditBox retainedInput;
  private Button oldAction;
  private Child child;
  private int stage, authors, originalWidth, originalHeight;
  private long frame;
  private boolean complete;

  private PlatformManagedHostChecks(
      ClientRegistration registration, PlatformFormProbe.Driver driver) {
    screens = ClientReform.using(registration).screens();
    this.driver = driver;
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private UiBody body() {
    return scope -> {
      authors++;
      marker = scope.local("marker", COUNT, 0);
      check(
          "repeated literal local access retains its exact cell",
          marker == scope.local("marker", COUNT, 99));
      form =
          SubjectForms.of(
              scope,
              DocumentId.parse("example:managed_subject"),
              TEXT,
              "seed",
              List.of(
                  new SubjectForms.Text<>(
                      "name",
                      UiText.of(Component.literal("Name")),
                      UiText.of(Component.empty()),
                      TEXT,
                      new UiLens<>(value -> value, (before, value) -> value))));
      var increment =
          new UiCommand<Void>() {
            public List<UiRead<?>> dependencies() {
              return List.of(marker);
            }

            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(Void ignored) {
              marker.replace(marker.snapshot().value() + 1);
              return new UiActionResult.Applied();
            }
          };
      return Views.column(
          "example",
          form.content(),
          Views.action("marker-action", Component.literal("Change marker"), increment));
    };
  }

  private void key(String value) {
    NativeClientProbe.key(NativeScreens.current(client), "key.keyboard." + value, true);
    NativeClientProbe.key(NativeScreens.current(client), "key.keyboard." + value, false);
  }

  public boolean tick() throws Exception {
    if (stage > 0 && stage < 90 && PlatformFrameObservations.sequence() - frame < 4) return false;
    switch (stage) {
      case 0 -> {
        if (threadCheck == null) {
          threadCheck =
              CompletableFuture.supplyAsync(
                  () -> {
                    try {
                      screens.create(
                          parent,
                          Component.literal("Wrong-thread admission"),
                          scope -> {
                            offThreadAuthors++;
                            return Views.text(
                                "body", Component.literal("Should not mount"), Component.empty());
                          });
                      return false;
                    } catch (IllegalStateException refused) {
                      return refused.getMessage().contains("native client thread");
                    }
                  },
                  NativeClientProbe.ioPool());
          return false;
        }
        if (!threadCheck.isDone()) return false;
        wrongThreadRefused = threadCheck.join() && offThreadAuthors == 0;
        check("wrong native thread refuses before managed authoring", wrongThreadRefused);
        originalWidth = client.getWindow().getWidth();
        originalHeight = client.getWindow().getHeight();
        host =
            screens.create(
                parent,
                Component.literal("Managed component"),
                body(),
                ManagedScreenOptions.standard().withTheme(declaredTheme));
        check(
            "creation exposes one unopened native screen without authoring",
            host.state() == HostState.CREATED && host.isOpen() && authors == 0);
        host.open();
        next(1);
      }
      case 1 -> {
        check(
            "actual native initialization authors once",
            host.state() == HostState.ACTIVE
                && NativeScreens.current(client) == host.screen()
                && authors == 1);
        customThemeRetained = ((NativeFormScreen) host.screen()).theme().equals(declaredTheme);
        check("managed host uses its declared immutable theme", customThemeRetained);
        retainedInput = input(host.screen(), "Name");
        replace(host.screen(), retainedInput, "kept");
        key("enter");
        oldAction = button(host.screen(), "Change marker");
        PlatformWidgets.click(host.screen(), oldAction);
        next(2);
      }
      case 2 -> {
        check(
            "original subject and keyed state accept native controls",
            form.value().snapshot().value().equals("kept") && marker.snapshot().value() == 1);
        focus(host.screen(), retainedInput);
        retainedInput.setCursorPosition(1);
        retainedInput.setHighlightPos(3);
        var result = host.openChild(parentScreen -> child = new Child(parentScreen, false));
        check(
            "declared child suspends the owned presentation",
            result instanceof UiActionResult.Applied
                && host.state() == HostState.SUSPENDED
                && NativeScreens.current(client) == child);
        NativeClientProbe.pressRetired(oldAction);
        retainedInput.insertText("bad");
        check(
            "suspended callbacks cannot change retained state",
            form.value().snapshot().value().equals("kept") && marker.snapshot().value() == 1);
        next(3);
      }
      case 3 -> {
        PlatformWidgets.click(child, button(child, "Return"));
        next(4);
      }
      case 4 -> {
        check(
            "declared native return retains root, subject, local state and selection",
            host.state() == HostState.ACTIVE
                && authors == 1
                && marker.snapshot().value() == 1
                && form.value().snapshot().value().equals("kept")
                && input(host.screen(), "Name") == retainedInput
                && retainedInput.getCursorPosition() == 1
                && retainedInput.getHighlighted().equals("ep"));
        NativeClientProbe.resize(client, 720, 480);
        next(5);
      }
      case 5 -> {
        geometry(host.screen());
        check(
            "real resize preserves the managed component identity",
            authors == 1
                && retainedInput.getCursorPosition() == 1
                && retainedInput.getHighlighted().equals("ep"));
        resourceReload = client.reloadResourcePacks();
        next(50);
      }
      case 50 -> {
        if (!resourceReload.isDone() || !NativeClientProbe.ready(client)) return false;
        resourceReload.join();
        resourceReloaded = true;
        check(
            "actual resource reload retains the managed subject, root and caret",
            authors == 1
                && form.value().snapshot().value().equals("kept")
                && retainedInput == input(host.screen(), "Name")
                && retainedInput.getCursorPosition() == 1
                && retainedInput.getHighlighted().equals("ep")
                && ((NativeFormScreen) host.screen()).theme().equals(declaredTheme));
        driver.capture("managed-host-retained.png", () -> next(6));
        stage = 99;
      }
      case 6 -> {
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        var result =
            host.openChild(
                ignored -> {
                  throw new IllegalStateException("fixture before native handoff");
                });
        check(
            "factory failure before handoff leaves the current parent usable",
            result instanceof UiActionResult.Refused
                && host.state() == HostState.ACTIVE
                && NativeScreens.current(client) == host.screen());
        check(
            "transition failure remains an independent lifecycle report",
            host.lifecycleReport().issues().stream()
                .anyMatch(issue -> issue.code().equals("host.child_factory_failed")));
        var opened = host.openChild(parentScreen -> child = new Child(parentScreen, false));
        check(
            "an explicit second child remains admitted after the failed factory",
            opened instanceof UiActionResult.Applied);
        host.close();
        check(
            "closing a suspended parent leaves the borrowed child current",
            host.state() == HostState.CLOSED
                && NativeScreens.current(client) == child
                && child.removals == 0);
        boolean refused = false;
        try {
          PlatformWidgets.click(child, button(child, "Return"));
        } catch (PolicyRefusal expected) {
          refused =
              expected.report().issues().stream()
                  .anyMatch(issue -> issue.code().equals("host.closed"));
        }
        check(
            "a closed parent cannot revive from its old child's return",
            refused && NativeScreens.current(client) == child && authors == 1);
        host.close();
        check(
            "repeated close preserves the prior lifecycle failure",
            !host.lifecycleReport().valid());
        NativeScreens.open(client, parent);
        next(7);
      }
      case 7 -> {
        foreignHost =
            screens.create(
                parent,
                Component.literal("Foreign replacement control"),
                scope -> Views.text("body", Component.literal("Owned"), Component.empty()));
        foreignHost.open();
        var foreign = new Child(parent, false);
        NativeScreens.open(client, foreign);
        check(
            "actual foreign replacement finally retires its managed owner",
            foreignHost.state() == HostState.CLOSED
                && !foreignHost.isOpen()
                && NativeScreens.current(client) == foreign);
        foreignHost.close();
        foreignHost.back();
        check(
            "close and Back never navigate over another current screen",
            NativeScreens.current(client) == foreign);
        NativeScreens.open(client, parent);
        next(8);
      }
      case 8 -> {
        failedHost =
            screens.create(
                parent,
                Component.literal("Construction failure control"),
                scope -> {
                  scope.local("allocated", COUNT, 1);
                  throw new IllegalStateException("fixture partial body failure");
                });
        boolean failed = false;
        try {
          failedHost.open();
        } catch (IllegalStateException expected) {
          failed = true;
        }
        check(
            "a throwing body closes its partial owned scope",
            failed
                && failedHost.state() == HostState.CLOSED
                && failedHost.lifecycleReport().issues().stream()
                    .anyMatch(issue -> issue.code().equals("host.construction_failed")));
        failedHost.close();
        NativeScreens.open(client, parent);
        next(9);
      }
      case 9 -> {
        enteredFailureHost =
            screens.create(
                parent,
                Component.literal("Entered child failure control"),
                scope -> Views.text("body", Component.literal("Owned"), Component.empty()));
        enteredFailureHost.open();
        var result =
            enteredFailureHost.openChild(parentScreen -> child = new Child(parentScreen, true));
        check(
            "native failure after possible entry inspects the actual current child",
            result instanceof UiActionResult.Refused
                && NativeScreens.current(client) == child
                && enteredFailureHost.state() == HostState.SUSPENDED);
        enteredFailureHost.close();
        check(
            "entered failure cleanup does not overwrite the child screen",
            NativeScreens.current(client) == child
                && enteredFailureHost.state() == HostState.CLOSED
                && !enteredFailureHost.lifecycleReport().valid());
        NativeScreens.open(client, parent);
        next(10);
      }
      case 10 -> {
        redirectingHost =
            screens.create(
                parent,
                Component.literal("Redirecting parent"),
                scope -> Views.text("body", Component.literal("Parent"), Component.empty()));
        nestedHost =
            screens.create(
                parent,
                Component.literal("Nested native destination"),
                scope -> Views.text("body", Component.literal("Destination"), Component.empty()));
        redirectingHost.open();
        var result =
            redirectingHost.openChild(
                parentScreen -> {
                  var redirect = new Child(parentScreen, false);
                  redirect.onInit = nestedHost::open;
                  return redirect;
                });
        check(
            "nested native navigation retires only the abandoned parent",
            result instanceof UiActionResult.Refused
                && redirectingHost.state() == HostState.CLOSED
                && nestedHost.state() == HostState.ACTIVE
                && NativeScreens.current(client) == nestedHost.screen());
        PlatformWidgets.click(nestedHost.screen(), button(nestedHost.screen(), "Back"));
        check(
            "native Back closes the component and returns to its original parent",
            nestedHost.state() == HostState.CLOSED && NativeScreens.current(client) == parent);
        cleanupHost =
            screens.create(
                parent,
                Component.literal("Cleanup failure control"),
                scope -> {
                  scope.onRetire(
                      () -> {
                        cleanupAttempts++;
                        throw new IllegalStateException("fixture cleanup failure");
                      });
                  scope.onRetire(() -> cleanupAttempts++);
                  return Views.text("body", Component.literal("Owned"), Component.empty());
                });
        cleanupHost.open();
        cleanupHost.close();
        check(
            "independent cleanup hooks are all attempted and failure remains observable",
            cleanupAttempts == 2
                && cleanupHost.state() == HostState.CLOSED
                && cleanupHost.lifecycleReport().issues().stream()
                    .anyMatch(issue -> issue.code().equals("host.cleanup_failed")));
        cleanupHost.close();
        check(
            "repeated close never erases a prior cleanup failure",
            !cleanupHost.lifecycleReport().valid());
        NativeScreens.open(client, parent);
        budgetHost =
            screens.create(
                parent,
                Component.literal("Budget refusal"),
                scope -> {
                  budgetAuthors++;
                  return Views.text("body", Component.literal("Not admitted"), Component.empty());
                },
                ManagedScreenOptions.standard()
                    .withLimits(new UiLimits(1, 32, 1024, 2048, 8192, 4096, 1_048_576)));
        try {
          budgetHost.open();
        } catch (PolicyRefusal refused) {
          budgetRefused =
              refused.report().issues().stream()
                  .anyMatch(issue -> issue.code().equals("ui.budget_exceeded"));
        }
        check(
            "native scope budget refusal retires partial construction before body",
            budgetRefused && budgetAuthors == 0 && !budgetHost.isOpen());
        NativeScreens.open(client, parent);
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class Child extends NativeFormScreen {
    private final Screen parentScreen;
    private final boolean fail;
    int removals;
    Runnable onInit = () -> {};

    Child(Screen parentScreen, boolean fail) {
      super(Component.literal("Owned fixture child"), parentScreen);
      this.parentScreen = parentScreen;
      this.fail = fail;
    }

    protected void init() {
      addRenderableWidget(
          Button.builder(
                  Component.literal("Return"), ignored -> NativeScreens.open(client, parentScreen))
              .bounds(8, 8, 100, 20)
              .build());
      if (fail) throw new IllegalStateException("fixture after native screen assignment");
      onInit.run();
    }

    public void removed() {
      removals++;
    }
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    result.addProperty("stage", stage);
    result.addProperty("authors", authors);
    result.addProperty("wrongThreadRefused", wrongThreadRefused);
    result.addProperty("resourceReloaded", resourceReloaded);
    result.addProperty("budgetRefused", budgetRefused);
    result.addProperty("customThemeRetained", customThemeRetained);
    result.add("checks", checks.deepCopy());
    result.addProperty(
        "closed",
        host != null
            && !host.isOpen()
            && foreignHost != null
            && !foreignHost.isOpen()
            && failedHost != null
            && !failedHost.isOpen()
            && enteredFailureHost != null
            && !enteredFailureHost.isOpen()
            && redirectingHost != null
            && !redirectingHost.isOpen()
            && nestedHost != null
            && !nestedHost.isOpen()
            && cleanupHost != null
            && !cleanupHost.isOpen()
            && budgetHost != null
            && !budgetHost.isOpen());
    result.addProperty(
        "scope",
        "Actual managed native lifetime/child/failure and original borrowed mount; no GPU drain, physical input, shutdown registry or all-target claim");
    return result;
  }

  public void close() {
    for (var item :
        new ManagedScreen[] {
          host,
          foreignHost,
          failedHost,
          enteredFailureHost,
          redirectingHost,
          nestedHost,
          cleanupHost,
          budgetHost
        }) if (item != null) item.close();
    NativeClientProbe.resize(client, originalWidth, originalHeight);
    NativeScreens.open(client, parent);
  }
}
