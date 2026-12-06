package design.inherent.reform.minecraft.command;

import design.inherent.reform.migration.*;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.storage.OwnedFile;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Shared human feedback from typed migration facts; never source IO or an authority decision. */
public final class MigrationFeedback {
  private MigrationFeedback() {}

  private static MutableComponent label(String family, Enum<?> value, String fallback) {
    return Component.translatableWithFallback(
        "reform.migration." + family + "." + value.name().toLowerCase(Locale.ROOT), fallback);
  }

  public static Component state(SourceSchemaState state) {
    return label(
        "state",
        state,
        switch (state) {
          case MISSING -> "No saved settings";
          case CURRENT -> "Current format";
          case UPGRADE_AVAILABLE -> "Upgrade available";
          case UNVERSIONED -> "No declared version";
          case UNSUPPORTED -> "Unsupported version";
          case TOO_NEW -> "Newer version";
          case INVALID -> "Invalid saved settings";
          case UNAVAILABLE -> "Saved settings unavailable";
        });
  }

  public static Component inspection(MigrationInspection value) {
    return Component.translatableWithFallback(
        "reform.migration.inspection",
        "%s. Source version: %s; expected: %s.",
        state(value.state()),
        value.observedVersion().isPresent()
            ? value.observedVersion().getAsInt()
            : Component.translatableWithFallback("reform.migration.not_reported", "Not reported"),
        value.expectedVersion());
  }

  public static Component relation(SourceRelation value) {
    return label(
        "relation",
        value,
        switch (value) {
          case ORIGINAL -> "Matches retained original bytes";
          case TARGET -> "Matches retained target bytes";
          case OTHER -> "Matches neither retained revision";
          case MISSING -> "Source is missing";
          case UNAVAILABLE -> "Source could not be inspected";
        });
  }

  public static Component persistence(OwnedFile.Persistence value) {
    return label(
        "persistence",
        value,
        switch (value) {
          case REFUSED -> "Not saved";
          case FAILED -> "Save failed; review the details";
          case UNKNOWN -> "Unknown; inspect before retrying";
          case SAVED -> "Saved";
          case UNCHANGED -> "Unchanged";
        });
  }

  public static Component application(CommitReceipt.Application value) {
    return label(
        "application",
        value,
        switch (value) {
          case NOT_ATTEMPTED -> "Not attempted";
          case APPLIED -> "Applied by the owner";
          case STAGED -> "Waiting for the declared application boundary";
          case PARTIAL -> "Partially applied; requirements remain";
          case REFUSED -> "Not applied";
          case UNAVAILABLE -> "Not confirmed; inspect before retrying";
        });
  }

  public static Component phase(MigrationPhase value) {
    return label(
        "phase",
        value,
        switch (value) {
          case PREPARING -> "Preparing recovery";
          case PREPARED -> "Recovery prepared";
          case WRITE_ENTERED -> "Replacement may have entered";
          case SOURCE_CONFIRMED -> "Saved bytes confirmed";
          case PUBLICATION_PENDING -> "Application not confirmed";
          case SETTLED -> "Recovery record complete";
          case CANCELLED -> "Cancelled; inspect saved state";
          case HELD -> "Needs recovery";
        });
  }

  public static Component receipt(MigrationReceipt<?> value) {
    return Component.translatableWithFallback(
        "reform.migration.receipt",
        "Saved source: %s. Recovery: %s. Application: %s.",
        persistence(value.persistence()),
        phase(value.phase()),
        value
            .originalReceipt()
            .map(actual -> application(actual.application()))
            .orElseGet(
                () ->
                    Component.translatableWithFallback(
                        "reform.migration.application_not_established", "Not established")));
  }
}
