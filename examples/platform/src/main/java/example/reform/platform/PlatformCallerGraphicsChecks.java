package example.reform.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual public caller-owned graphics admission; no workflow, alternative actor, or renderer. */
final class PlatformCallerGraphicsChecks implements PlatformFormProbe.Scene {
  private static final DocumentId ID = DocumentId.parse("fixture:caller_graphics");
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private final UUID generation = UUID.randomUUID(), source = UUID.randomUUID();
  private final CompletableFuture<Void> entered = new CompletableFuture<>(),
      gate = new CompletableFuture<>();
  private ClientEditor<PlatformAuditionChecks.Profile> editor;
  private ClientEditor<PlatformWorkflowExample.Preferences> other;
  private OwnerContext owner;
  private ClientGraphicHost host;
  private ClientGraphicHost.View<PlatformAuditionChecks.Profile, Integer> view;
  private ClientGraphicHost.Attempt attempt;
  private DraftRevision revision;
  private Path file;
  private byte[] bytes;
  private int stage, draftEntries, loadedEntries;
  private boolean complete;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "CALLER_GRAPHICS", ignored -> new PlatformCallerGraphicsChecks());
  }

  private OwnerContext owner(OwnerContext.Limits limits) {
    return new OwnerContext(
        client::execute,
        NativeClientProbe.ioPool(),
        () -> {
          if (!client.isSameThread())
            throw new IllegalStateException("Actual native thread required");
        },
        limits);
  }

  private void check(String label, boolean valid) {
    if (!valid) throw new AssertionError(label);
    checks.add(label);
  }

  private void refused(String label, Runnable action) {
    try {
      action.run();
      throw new AssertionError(label + ": unexpectedly admitted");
    } catch (IllegalArgumentException | PolicyRefusal expected) {
      checks.add(label);
    }
  }

  private <T> ClientEditor<T> retain(ClientFileSettings<T> settings, String title) {
    var screen = settings.screen(parent, Component.literal(title));
    if (!(screen instanceof SettingsScreen<?> actual))
      throw new AssertionError("Actual source is not ready: " + screen.getClass().getName());
    @SuppressWarnings("unchecked")
    var typed = (SettingsScreen<T>) actual;
    return ClientEditor.retain(typed);
  }

  private ReferenceStamp stamp() {
    return new ReferenceStamp(source, ID, generation, "caller-generation");
  }

  private ClientGraphicProvider<PlatformAuditionChecks.Profile, Integer> provider() {
    return new ClientGraphicProvider<>() {
      public DocumentId id() {
        return ID;
      }

      public ValueType<Integer> subjectType() {
        return ValueTypes.integer(0, 1);
      }

      public GraphicLimits limits() {
        return PlatformAuditionChecks.LIMITS;
      }

      public ReferenceStamp resourceStamp() {
        return stamp();
      }

      public CompletionStage<GraphicScenePreparation> prepare(
          GraphicRequest<PlatformAuditionChecks.Profile, Integer> request, ClientGraphicWork work) {
        draftEntries++;
        check(
            "provider receives complete actual retained draft",
            request
                .input()
                .candidate()
                .value()
                .equals(new PlatformAuditionChecks.Profile("fixture:base", "fixture:base", 64)));
        return work.onWorker(
            () -> {
              if (request.subject() == 1) {
                entered.complete(null);
                gate.get(15, java.util.concurrent.TimeUnit.SECONDS);
              }
              work.checkpoint();
              return new GraphicScenePreparation.Ready(
                  new GraphicSceneData(
                      request.stamp(),
                      PlatformMeshChecks.pattern(),
                      GraphicCamera.STANDARD,
                      List.of()));
            });
      }
    };
  }

  private ClientLoadedGraphicProvider<Integer> loaded() {
    return new ClientLoadedGraphicProvider<>() {
      public DocumentId id() {
        return ID;
      }

      public ValueType<Integer> subjectType() {
        return ValueTypes.integer(0, 1);
      }

      public GraphicLimits limits() {
        return PlatformAuditionChecks.LIMITS;
      }

      public ReferenceStamp resourceStamp() {
        return stamp();
      }

      public CompletionStage<GraphicScenePreparation> prepare(
          LoadedGraphicRequest<Integer> request, ClientGraphicWork work) {
        loadedEntries++;
        check(
            "loaded-only request has explicit loaded provenance",
            request.stamp().kind() == GraphicSourceStamp.Kind.LOADED);
        return work.onWorker(
            () ->
                new GraphicScenePreparation.Ready(
                    new GraphicSceneData(
                        request.stamp(),
                        PlatformMeshChecks.pattern(),
                        GraphicCamera.STANDARD,
                        List.of())));
      }
    };
  }

  private boolean empty(ClientGraphicHost host) {
    return host.nativeOwnership().bytes() == 0
        && host.nativeOwnership().resources() == 0
        && host.retainedOutput().bytes() == 0
        && host.retainedOutput().resources() == 0
        && host.retainedInput().bytes() == 0
        && host.retainedInput().resources() == 0;
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (PlatformAuditionChecks.settings.status().lifecycle()
                != ClientFileSettings.Lifecycle.READY
            || PlatformWorkflowExample.settings().status().lifecycle()
                != ClientFileSettings.Lifecycle.READY) return false;
        editor = retain(PlatformAuditionChecks.settings, "Borrowed original editor");
        other = retain(PlatformWorkflowExample.settings(), "Unadmitted original editor");
        NativeScreens.open(client, editor.screen());
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/audition_profiles.json");
        bytes = Files.readAllBytes(file);
        stage++;
      }
      case 1 -> {
        if (editor.busy() || !editor.canSubmit()) return false;
        revision = DraftRevision.of(editor.view().snapshot().orElseThrow());
        var finite = owner(new OwnerContext.Limits(4, 1, 1));
        var context = ClientViewContext.borrow(finite);
        refused(
            "invalid view bound leaves cleanup admission free",
            () -> context.openGraphics(PlatformAuditionChecks.LIMITS, 0, List.of()));
        var first = context.openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of());
        refused(
            "full lifetime hook budget refuses another host",
            () -> context.openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of()));
        refused(
            "failed view operation admission releases its access",
            () -> first.openLoaded(loaded()));
        try (var access = finite.access(() -> true, () -> false)) {
          check("failed view leaves finite access reusable", access.isOpen());
        }
        first.close();
        var replacement = context.openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of());
        replacement.close();
        finite.close();
        check("explicit close unregisters lifetime hook", !context.isOpen());
        owner = owner(OwnerContext.Limits.STANDARD);
        var borrowed = ClientViewContext.borrow(owner);
        refused(
            "duplicate editors refused before host allocation",
            () -> borrowed.openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of(editor, editor)));
        var admitted = new ArrayList<ClientEditor<?>>();
        admitted.add(editor);
        host = borrowed.openGraphics(PlatformAuditionChecks.LIMITS, 1, admitted);
        admitted.clear();
        refused(
            "wrong retained editor refused without provider entry",
            () ->
                host.open(
                    other,
                    new ClientGraphicProvider<PlatformWorkflowExample.Preferences, Integer>() {
                      public DocumentId id() {
                        throw new AssertionError("Unadmitted provider inspected");
                      }

                      public ValueType<Integer> subjectType() {
                        throw new AssertionError("Unadmitted provider inspected");
                      }

                      public GraphicLimits limits() {
                        throw new AssertionError("Unadmitted provider inspected");
                      }

                      public ReferenceStamp resourceStamp() {
                        throw new AssertionError("Unadmitted provider entered");
                      }

                      public CompletionStage<GraphicScenePreparation> prepare(
                          GraphicRequest<PlatformWorkflowExample.Preferences, Integer> input,
                          ClientGraphicWork work) {
                        throw new AssertionError("Unadmitted provider entered");
                      }
                    }));
        view = host.open(editor, provider());
        refused("finite view allowance refuses second view", () -> host.openLoaded(loaded()));
        check(
            "host admission does not prepare or mutate draft",
            draftEntries == 0
                && loadedEntries == 0
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        attempt = view.request(0);
        stage++;
      }
      case 2 -> {
        if (!attempt.completion().toCompletableFuture().isDone()) return false;
        check(
            "caller-owned real draft capture prepares native graphic",
            attempt.completion().toCompletableFuture().join().state()
                    == ClientGraphicHost.State.READY
                && host.nativeOwnership().bytes() > 0);
        owner.close();
        check(
            "owner close retires host without closing borrowed editors",
            empty(host)
                && editor.isOpen()
                && other.isOpen()
                && view.snapshot().state() == ClientGraphicHost.State.CLOSED);
        refused(
            "closed caller lifetime cannot reopen graphics",
            () ->
                ClientViewContext.borrow(owner)
                    .openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of(editor)));
        owner = owner(OwnerContext.Limits.STANDARD);
        host =
            ClientViewContext.borrow(owner)
                .openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of());
        refused("empty editor admission cannot capture draft", () -> host.open(editor, provider()));
        attempt = host.openLoaded(loaded()).request(0);
        stage++;
      }
      case 3 -> {
        if (!attempt.completion().toCompletableFuture().isDone()) return false;
        check(
            "loaded-only host prepares without synthetic document",
            attempt.completion().toCompletableFuture().join().state()
                == ClientGraphicHost.State.READY);
        host.close();
        check(
            "explicit host close preserves caller context and borrowed editor",
            owner.isOpen() && editor.isOpen() && empty(host));
        host =
            ClientViewContext.borrow(owner)
                .openGraphics(PlatformAuditionChecks.LIMITS, 1, List.of(editor));
        view = host.open(editor, provider());
        attempt = view.request(1);
        stage++;
      }
      case 4 -> {
        if (!entered.isDone()) return false;
        owner.close();
        check(
            "entered work stays pending until provider exits",
            !attempt.completion().toCompletableFuture().isDone());
        gate.complete(null);
        stage++;
      }
      case 5 -> {
        if (!attempt.completion().toCompletableFuture().isDone()) return false;
        check(
            "late entered result cannot revive closed host",
            view.snapshot().state() == ClientGraphicHost.State.CLOSED && empty(host));
        check(
            "borrowed editor remains usable with original revision",
            editor.isOpen()
                && editor.canSubmit()
                && revision.equals(DraftRevision.of(editor.view().snapshot().orElseThrow())));
        check("source file unchanged", java.util.Arrays.equals(bytes, Files.readAllBytes(file)));
        check("exact preparation count", draftEntries == 2 && loadedEntries == 1);
        complete = true;
        return true;
      }
      default -> throw new AssertionError("Unexpected caller stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("passed", complete);
    out.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    out.add("checks", checks.deepCopy());
    out.addProperty("stage", stage);
    out.addProperty("draftPrepares", draftEntries);
    out.addProperty("loadedPrepares", loadedEntries);
    out.addProperty(
        "scope",
        "Public caller-owned graphics host and original standalone retained editors; no workflow. Actual packaged native capture/material preparation and entered-work retirement, not composed browser, rendered viewport, GPU-use completion, source revocation, or consumer acceptance.");
    return out;
  }

  public String diagnostic() {
    return "caller graphics stage=" + stage;
  }

  public void close() {
    gate.complete(null);
    if (host != null) host.close();
    if (owner != null) owner.close();
    if (editor != null) editor.close();
    if (other != null) other.close();
    NativeScreens.open(client, parent);
  }
}
