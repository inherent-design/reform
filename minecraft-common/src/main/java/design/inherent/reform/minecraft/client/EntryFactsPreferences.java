package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.storage.OwnedFile;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;

/** Physical-client owner. File work runs on the existing bounded workers, never in paint/help. */
final class EntryFactsPreferences {
  private static final org.slf4j.Logger LOGGER =
      org.slf4j.LoggerFactory.getLogger(EntryFactsPreferences.class);

  record State(ClientEntryFacts.Mode mode, boolean busy, Component problem, Throwable failure) {}

  private static final AtomicReference<State> state =
      new AtomicReference<>(new State(ClientEntryFacts.Mode.QUIET_LABELS, false, null, null));
  private static EntryFactsPreferenceFile file;
  private static EntryFactsPreferenceFile.Read observed;

  static State current() {
    return state.get();
  }

  static void initialize() {
    ClientSettingsRuntime.requireClientThread();
    if (file != null) return;
    file = new EntryFactsPreferenceFile(NativeSettingFactsLocation.directory());
    reload();
  }

  static void reload() {
    ClientSettingsRuntime.requireClientThread();
    if (state.get().busy()) return;
    var prior = state.get();
    state.set(new State(prior.mode(), true, prior.problem(), prior.failure()));
    try {
      CompletableFuture.runAsync(
          () -> {
            try {
              var read = file.read();
              observed = read;
              state.set(new State(read.mode(), false, null, null));
            } catch (java.io.IOException | RuntimeException failed) {
              LOGGER.warn(
                  "presentation.preference.read_failed: retained library preference", failed);
              observed = null;
              state.set(
                  new State(
                      prior.mode(),
                      false,
                      message(
                          "load_failed",
                          "Presentation preference could not be read. The file is unchanged; check it, then choose Reload presentation preference."),
                      failed));
            }
          },
          ClientSettingsRuntime.workers());
    } catch (RuntimeException refused) {
      state.set(
          new State(
              prior.mode(),
              false,
              message(
                  "not_started",
                  "Presentation preference could not be started. Choose Reload presentation preference to try again."),
              refused));
    }
  }

  static void select(ClientEntryFacts.Mode mode) {
    ClientSettingsRuntime.requireClientThread();
    var prior = state.get();
    if (prior.busy() || observed == null) return;
    var expected = observed;
    state.set(new State(prior.mode(), true, null, null));
    try {
      CompletableFuture.runAsync(
          () -> {
            final OwnedFile.Result result;
            try {
              result = file.save(expected, mode);
            } catch (RuntimeException failed) {
              observed = null;
              LOGGER.warn("presentation.preference.save_unknown: check before retrying", failed);
              state.set(
                  new State(
                      prior.mode(),
                      false,
                      message(
                          "save_unconfirmed",
                          "Presentation preference was not confirmed. Check the file, then reload it before saving again."),
                      failed));
              return;
            }
            boolean confirmed =
                result.state() == OwnedFile.Persistence.SAVED
                    || result.state() == OwnedFile.Persistence.UNCHANGED;
            if (!confirmed)
              LOGGER.warn(
                  "presentation.preference.save_unconfirmed: {}",
                  result.state(),
                  result.failure().orElse(null));
            observed =
                confirmed
                    ? new EntryFactsPreferenceFile.Read(result.observed().orElseThrow(), mode)
                    : null;
            state.set(
                new State(
                    confirmed ? mode : prior.mode(),
                    false,
                    confirmed
                        ? null
                        : message(
                            "save_unconfirmed",
                            "Presentation preference was not confirmed. Check the file, then reload it before saving again."),
                    result.failure().orElse(null)));
          },
          ClientSettingsRuntime.workers());
    } catch (RuntimeException refused) {
      state.set(
          new State(
              prior.mode(),
              false,
              message(
                  "not_started",
                  "Presentation preference could not be started. Choose Reload presentation preference to try again."),
              refused));
    }
  }

  static boolean canSelect() {
    return !state.get().busy() && observed != null;
  }

  static Component help() {
    var current = state.get();
    return current.problem() != null
        ? current.problem().copy()
        : message(
            "help",
            "Changes only setting fact labels in this client. Values, drafts, and application requirements are unchanged.");
  }

  private static Component message(String key, String fallback) {
    return Component.translatableWithFallback("reform.settings.facts.preference." + key, fallback);
  }

  private EntryFactsPreferences() {}
}
