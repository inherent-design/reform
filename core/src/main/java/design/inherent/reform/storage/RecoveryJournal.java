package design.inherent.reform.storage;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.PolicyRefusal;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Bounded source-local recovery metadata. Original file owners supply actual authorization and
 * serialize calls on their existing lane. This class never writes a configuration source.
 */
public final class RecoveryJournal<T> {
  /** Verified retained material, not a write, resume, or confirmation capability. */
  /** Internal boundary evidence: recovery preparation was admitted, but did not finish. */
  public static final class PreparationFailure extends IOException {
    private static final long serialVersionUID = 1L;
    private final UUID operation;

    private PreparationFailure(UUID operation, Exception cause) {
      super("Recovery preparation did not complete", cause);
      this.operation = operation;
    }

    public UUID operationId() {
      return operation;
    }
  }

  public static final class Entry {
    private final Object journal;
    private final RecoveryRecord intent, last;
    private final byte[] original, target;
    private final String lastHash;
    private final long byteCount;
    private final boolean declarationsMatch,
        writeEntered,
        publicationPending,
        confirmedSourceRecorded;

    private Entry(
        Object journal,
        RecoveryRecord intent,
        RecoveryRecord last,
        byte[] original,
        byte[] target,
        String lastHash,
        long byteCount,
        boolean declarationsMatch,
        boolean writeEntered,
        boolean publicationPending,
        boolean confirmedSourceRecorded) {
      this.journal = journal;
      this.intent = intent;
      this.last = last;
      this.original = original.clone();
      this.target = target.clone();
      this.lastHash = lastHash;
      this.byteCount = byteCount;
      this.declarationsMatch = declarationsMatch;
      this.writeEntered = writeEntered;
      this.publicationPending = publicationPending;
      this.confirmedSourceRecorded = confirmedSourceRecorded;
    }

    public int historyOrder() {
      return intent.historyOrder();
    }

    /** Historical recorded observation, never a substitute for current source readback. */
    public boolean confirmedSourceRecorded() {
      return confirmedSourceRecorded;
    }

    public UUID operationId() {
      return intent.operation();
    }

    public DocumentId documentId() {
      return intent.document();
    }

    public MigrationKind kind() {
      return intent.kind();
    }

    public MigrationPhase phase() {
      return last.phase();
    }

    public OptionalInt fromVersion() {
      return optionalInt(intent.fromVersion());
    }

    public OptionalInt toVersion() {
      return optionalInt(intent.toVersion());
    }

    public SourceSchemaState fromState() {
      return intent.fromState();
    }

    public SourceSchemaState toState() {
      return intent.toState();
    }

    public String originalHash() {
      return intent.originalHash();
    }

    public String targetHash() {
      return intent.targetHash();
    }

    public int originalBytes() {
      return intent.originalBytes();
    }

    public int targetBytes() {
      return intent.targetBytes();
    }

    public int sequence() {
      return last.sequence();
    }

    public int reservedStateRecords() {
      return intent.reservedStateRecords();
    }

    public long reservedBytes() {
      return intent.reservedBytes();
    }

    public long byteCount() {
      return byteCount;
    }

    public String lastRecordHash() {
      return lastHash;
    }

    public boolean declarationsMatch() {
      return declarationsMatch;
    }

    public boolean publicationMayHaveEntered() {
      return publicationPending;
    }

    public boolean writeEntered() {
      return writeEntered;
    }

    public Optional<OwnedFile.Persistence> persistence() {
      return last.persistence();
    }

    public Optional<CommitReceipt.Application> application() {
      return last.application();
    }

    public Optional<UUID> clearsRestoreHold() {
      return intent.clearsRestoreHold();
    }

    public List<MigrationStepDescriptor> steps() {
      return intent.steps();
    }

    public RecoveryPointRef point() {
      return new RecoveryPointRef(operationId(), originalHash());
    }

    /** Source-private data, not a diagnostic or public report. */
    public String originalText() throws CharacterCodingException {
      return text(original);
    }

    /** Exact retained output; reading it never reruns a transform or serializer. */
    public String targetText() throws CharacterCodingException {
      return text(target);
    }

    public boolean settled() {
      if (phase() == MigrationPhase.CANCELLED) {
        if (publicationPending
            || application()
                .filter(value -> value != CommitReceipt.Application.NOT_ATTEMPTED)
                .isPresent()) return false;
        if (persistence().isEmpty()) return !writeEntered && !confirmedSourceRecorded;
        if (persistence().orElseThrow() == OwnedFile.Persistence.REFUSED)
          return !confirmedSourceRecorded;
        return persistence().orElseThrow() == OwnedFile.Persistence.UNCHANGED
            && originalHash().equals(targetHash())
            && application()
                .filter(value -> value == CommitReceipt.Application.NOT_ATTEMPTED)
                .isPresent();
      }
      return phase() == MigrationPhase.SETTLED
          && persistence().isPresent()
          && persistence().orElseThrow() != OwnedFile.Persistence.UNKNOWN
          && application().isPresent()
          && application().orElseThrow() != CommitReceipt.Application.UNAVAILABLE;
    }

    private static OptionalInt optionalInt(Optional<Integer> version) {
      return version.isPresent() ? OptionalInt.of(version.orElseThrow()) : OptionalInt.empty();
    }

    private static String text(byte[] bytes) throws CharacterCodingException {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString();
    }
  }

  private final Object identity = new Object();
  private final VersionedSource<T> source;
  private final MigrationOptions options;
  private final RecoveryFiles files;

  /** Construction is pure and allocates no files, owner, executor, or source writer. */
  public RecoveryJournal(VersionedSource<T> source, String ownerRole, MigrationOptions options) {
    this.source = Objects.requireNonNull(source);
    this.options = Objects.requireNonNull(options);
    files = new RecoveryFiles(source, ownerRole, options);
  }

  /** Bounded membership/size admission occurs before retaining any operation's payloads. */
  public List<Entry> inventory() throws IOException {
    var operations = files.operations();
    long total = 0;
    for (var operation : operations) {
      total = Math.addExact(total, files.byteCount(operation));
      if (total > options.retention().maximumBytes())
        throw capacity("Recovery inventory exceeds its byte limit.");
    }
    var result = new ArrayList<Entry>();
    for (var operation : operations) result.add(read(operation));
    var orders = new HashSet<Integer>();
    for (var entry : result)
      if (!orders.add(entry.historyOrder()))
        throw corrupt("Recovery history contains an ambiguous operation order.");
    result.sort(Comparator.comparingInt(Entry::historyOrder));
    return List.copyOf(result);
  }

  /** Bounded identity observation only; presence does not certify complete recovery material. */
  public boolean containsOperation(UUID operation) throws IOException {
    return files.operations().contains(Objects.requireNonNull(operation));
  }

  /**
   * Read-only strict chain/material validation. An unknown or partial entry is preserved and
   * refused.
   */
  public Entry read(UUID operation) throws IOException {
    Objects.requireNonNull(operation);
    var names = files.entries(operation);
    if (!names.containsAll(Set.of("original.bin", "target.bin", "intent.json")))
      throw corrupt("Recovery material is incomplete.");
    long size = files.byteCount(operation);
    byte[] intentBytes = files.readMetadata(operation, 0);
    var intent = RecoveryRecord.decode(intentBytes, options.limits());
    if (!intent.operation().equals(operation)
        || !intent.document().equals(source.schema().id())
        || !intent.sourceKey().equals(files.sourceKey())
        || intent.sequence() != 0)
      throw corrupt("Recovery identity does not match this actual source.");
    if (intentBytes.length > intent.reservedMetadataBytes())
      throw corrupt("Recovery intent exceeds its own reservation.");
    int states = names.size() - 3;
    if (states > intent.reservedStateRecords())
      throw corrupt("Recovery state count exceeds its reservation.");
    var expected = new TreeSet<>(Set.of("original.bin", "target.bin", "intent.json"));
    var last = intent;
    String prior = RecoveryFiles.hash(intentBytes);
    boolean entered = false;
    boolean publishing = false;
    boolean confirmed = false;
    for (int sequence = 1; sequence <= states; sequence++) {
      expected.add(String.format(Locale.ROOT, "state-%03d.json", sequence));
      byte[] bytes = files.readMetadata(operation, sequence);
      var record = RecoveryRecord.decode(bytes, options.limits());
      if (record.sequence() != sequence
          || !record.previousHash().equals(Optional.of(prior))
          || !intent.sameOperation(record)
          || bytes.length > intent.reservedMetadataBytes()
          || !transition(last.phase(), record.phase()))
        throw corrupt("Recovery sequence, basis, or predecessor digest does not match.");
      entered |= record.phase() == MigrationPhase.WRITE_ENTERED;
      publishing |= record.phase() == MigrationPhase.PUBLICATION_PENDING;
      confirmed |=
          record.phase() == MigrationPhase.SOURCE_CONFIRMED
              && record
                  .persistence()
                  .filter(
                      value ->
                          value == OwnedFile.Persistence.SAVED
                              || value == OwnedFile.Persistence.UNCHANGED)
                  .isPresent();
      last = record;
      prior = RecoveryFiles.hash(bytes);
    }
    if (!expected.equals(names))
      throw corrupt("Recovery membership is not the complete declared sequence.");
    byte[] original = files.readMaterial(operation, false);
    byte[] target = files.readMaterial(operation, true);
    if (original.length != intent.originalBytes()
        || target.length != intent.targetBytes()
        || !RecoveryFiles.hash(original).equals(intent.originalHash())
        || !RecoveryFiles.hash(target).equals(intent.targetHash()))
      throw corrupt("Recovery bytes disagree with the retained hashes or lengths.");
    if (!files
            .materialConfidentiality(operation, false)
            .digest()
            .equals(intent.confidentialityHash())
        || !files
            .materialConfidentiality(operation, true)
            .digest()
            .equals(intent.confidentialityHash()))
      throw corrupt("Recovery material permissions disagree with their retained policy.");
    // A byte-matching but malformed UTF-8 backup still cannot enter this source's text writer.
    Entry.text(original);
    Entry.text(target);
    if (!names.equals(files.entries(operation)))
      throw corrupt("Recovery membership changed during inspection.");
    return new Entry(
        identity,
        intent,
        last,
        original,
        target,
        prior,
        size,
        declarationsMatch(intent),
        entered,
        publishing,
        confirmed);
  }

  /**
   * Retain complete recovery material and PREPARED before the caller may enter its source writer.
   */
  public Entry begin(
      UUID operation, UUID context, VersionedSource.Prepared<T> prepared, Runnable current)
      throws IOException {
    return beginReviewed(operation, context, prepared, Optional.empty(), current);
  }

  /** The exact reviewed hold selection is an observation, never WRITE authority. */
  public Entry beginReviewed(
      UUID operation,
      UUID context,
      VersionedSource.Prepared<T> prepared,
      Optional<RecoveryPointRef> expectedHold,
      Runnable current)
      throws IOException {
    Objects.requireNonNull(current).run();
    if (options.policy() == MigrationPolicy.DISABLED)
      throw new PolicyRefusal("migration.disabled", "Source migration is disabled for this owner.");
    if (!source.owns(prepared) || !prepared.original().present())
      throw new PolicyRefusal(
          "migration.foreign_plan", "The preparation belongs to another source.");
    var retained = inventory();
    if (retained.stream().anyMatch(entry -> entry.operationId().equals(operation)))
      throw corrupt("The operation already exists; reconcile its retained records.");
    var actual = source.store().read();
    if (!actual.source().revision().equals(prepared.original().revision())
        || !actual.source().text().equals(prepared.original().text()))
      throw new PolicyRefusal("migration.source_conflict", "The source changed after preview.");
    var hold = restoreHold(retained, prepared.original().text().orElseThrow());
    if (!hold.equals(Objects.requireNonNull(expectedHold)))
      throw new PolicyRefusal(
          "migration.restore_hold",
          "The restore hold changed; review the current source before upgrading.");
    long occupied = retained.stream().mapToLong(Entry::byteCount).sum();
    int settled = (int) retained.stream().filter(Entry::settled).count();
    long reserved =
        files.reserve(
            occupied,
            settled,
            retained.size() - settled,
            prepared.original().text().orElseThrow().getBytes(StandardCharsets.UTF_8).length,
            prepared.targetText().getBytes(StandardCharsets.UTF_8).length);
    var confidentiality = files.confidentiality();
    var intent =
        RecoveryRecord.upgrade(
            operation,
            nextOrder(retained),
            context,
            source,
            prepared,
            files.sourceKey(),
            confidentiality.digest(),
            options,
            reserved,
            hold.map(RecoveryPointRef::operationId));
    try {
      var bytes =
          intent.encode(options.limits()); // refuse metadata capacity before any file effect
      current.run();
      files.writeMaterial(operation, prepared, confidentiality, current);
      files.writeMetadata(operation, 0, bytes, confidentiality, current);
      var first = read(operation);
      return append(
          first, context, MigrationPhase.PREPARED, Optional.empty(), Optional.empty(), current);
    } catch (IOException | RuntimeException failed) {
      throw new PreparationFailure(operation, failed);
    }
  }

  /**
   * Prepare retained output without invoking transforms or the current serializer. The only
   * possible bytes come from this binding's reverified operation, never a caller path or text.
   */
  public VersionedSource.RecoveryPrepared<T> prepareWrite(
      Entry expected, TextStore.Read<T> baseline) throws IOException {
    var entry = ownCurrent(expected);
    if (!source.store().owns(baseline))
      throw new PolicyRefusal("migration.foreign_plan", "The baseline belongs to another source.");
    var actual = source.store().read();
    if (!baseline.source().revision().equals(actual.source().revision())
        || !baseline.source().text().equals(actual.source().text())
        || actual.source().text().isEmpty())
      throw new PolicyRefusal("migration.source_conflict", "The source changed after inspection.");
    var hash =
        RecoveryFiles.hash(actual.source().text().orElseThrow().getBytes(StandardCharsets.UTF_8));
    if (!hash.equals(entry.originalHash()) && !hash.equals(entry.targetHash()))
      throw new PolicyRefusal(
          "migration.source_conflict", "The source matches neither retained revision.");
    var target = source.classify(entry.targetText());
    if (entry.kind() == MigrationKind.UPGRADE && target.state() != SourceSchemaState.CURRENT
        || entry.kind() == MigrationKind.RESTORE
            && (target.state() != entry.toState()
                || !target.observedVersion().equals(entry.toVersion())))
      throw new PolicyRefusal(
          "migration.declaration_changed",
          "The retained target no longer matches its declared schema.");
    return source.prepareRecovery(baseline, entry.targetText(), entry.operationId());
  }

  /** Retain the current bytes before an explicitly selected exact historical restore. */
  public Entry beginRestore(
      UUID operation,
      UUID context,
      RecoveryPointRef point,
      TextStore.Read<T> expected,
      Runnable current)
      throws IOException {
    Objects.requireNonNull(current).run();
    if (options.policy() == MigrationPolicy.DISABLED)
      throw new PolicyRefusal("migration.disabled", "Source migration is disabled for this owner.");
    if (!source.store().owns(expected) || !expected.source().present())
      throw new PolicyRefusal(
          "migration.foreign_plan", "Restore requires this source's captured existing bytes.");
    var retained = inventory();
    if (retained.stream().anyMatch(entry -> entry.operationId().equals(operation)))
      throw corrupt("The operation already exists; reconcile its retained records.");
    var selected =
        retained.stream()
            .filter(entry -> entry.point().equals(point))
            .findFirst()
            .orElseThrow(() -> corrupt("The selected recovery point is absent or changed."));
    if (!selected.declarationsMatch())
      throw new PolicyRefusal(
          "migration.declaration_changed",
          "The selected history requires explicit recovery review.");
    var actual = source.store().read();
    if (!actual.source().revision().equals(expected.source().revision())
        || !actual.source().text().equals(expected.source().text()))
      throw new PolicyRefusal(
          "migration.source_conflict", "The source changed after restore inspection.");
    var original = actual.source().text().orElseThrow();
    var target = selected.originalText();
    int settled = (int) retained.stream().filter(Entry::settled).count();
    long reserved =
        files.reserve(
            retained.stream().mapToLong(Entry::byteCount).sum(),
            settled,
            retained.size() - settled,
            original.getBytes(StandardCharsets.UTF_8).length,
            target.getBytes(StandardCharsets.UTF_8).length);
    var confidentiality = files.confidentiality();
    var intent =
        RecoveryRecord.restore(
            operation,
            nextOrder(retained),
            context,
            source,
            original,
            target,
            point,
            files.sourceKey(),
            confidentiality.digest(),
            options,
            reserved);
    try {
      var bytes = intent.encode(options.limits());
      current.run();
      files.writeMaterial(operation, original, target, confidentiality, current);
      files.writeMetadata(operation, 0, bytes, confidentiality, current);
      return append(
          read(operation),
          context,
          MigrationPhase.PREPARED,
          Optional.empty(),
          Optional.empty(),
          current);
    } catch (IOException | RuntimeException failed) {
      throw new PreparationFailure(operation, failed);
    }
  }

  /** Pure projection of this binding's verified captured history and source snapshot. */
  public Optional<RecoveryPointRef> restoreHold(List<Entry> retained, TextStore.Read<T> observed) {
    if (!source.store().owns(observed)
        || retained.stream().anyMatch(entry -> entry.journal != identity))
      throw new PolicyRefusal(
          "migration.foreign_plan",
          "The history or source observation belongs to another binding.");
    return observed.source().text().flatMap(text -> restoreHold(retained, text));
  }

  private Optional<RecoveryPointRef> restoreHold(List<Entry> retained, String observed) {
    String actualHash = RecoveryFiles.hash(observed.getBytes(StandardCharsets.UTF_8));
    Entry hold = null;
    for (var entry :
        retained.stream().sorted(Comparator.comparingInt(Entry::historyOrder)).toList()) {
      if (entry.kind() == MigrationKind.RESTORE && entry.targetHash().equals(actualHash))
        hold = entry;
      if (hold != null
          && entry.kind() == MigrationKind.UPGRADE
          && entry.confirmedSourceRecorded()
          && entry.clearsRestoreHold().filter(hold.operationId()::equals).isPresent()
          && entry.originalHash().equals(hold.targetHash())) hold = null;
    }
    return Optional.ofNullable(hold).map(Entry::point);
  }

  private static int nextOrder(List<Entry> retained) {
    int previous = retained.stream().mapToInt(Entry::historyOrder).max().orElse(0);
    if (previous == Integer.MAX_VALUE) throw capacity("Recovery history order is exhausted.");
    return previous + 1;
  }

  private Entry ownCurrent(Entry expected) throws IOException {
    if (Objects.requireNonNull(expected).journal != identity)
      throw new PolicyRefusal(
          "migration.foreign_plan", "The recovery observation belongs to another binding.");
    var actual = read(expected.operationId());
    if (!actual.declarationsMatch())
      throw new PolicyRefusal(
          "migration.declaration_changed",
          "Recovery declarations changed; inspect the retained history.");
    if (actual.sequence() != expected.sequence()
        || !actual.lastRecordHash().equals(expected.lastRecordHash()))
      throw new PolicyRefusal(
          "migration.source_conflict", "The recovery observation changed; inspect it again.");
    return actual;
  }

  /** Append one immutable observation after exact current-chain/declaration admission. */
  public Entry append(
      Entry expected,
      UUID context,
      MigrationPhase phase,
      Optional<OwnedFile.Persistence> persistence,
      Optional<CommitReceipt.Application> application,
      Runnable current)
      throws IOException {
    if (Objects.requireNonNull(expected).journal != identity)
      throw new PolicyRefusal(
          "migration.foreign_plan", "The journal observation belongs to another binding.");
    Objects.requireNonNull(current).run();
    var actual = read(expected.operationId());
    if (!actual.declarationsMatch())
      throw new PolicyRefusal(
          "migration.declaration_changed",
          "Recovery declarations changed; preserve the original operation for review.");
    if (expected.sequence()
        >= Math.min(expected.reservedStateRecords(), options.limits().maximumStateRecords()))
      throw capacity("Recovery state admission has no room for another observation.");
    if (!transition(expected.phase(), phase))
      throw corrupt("The requested recovery transition is not admitted.");
    var next =
        expected.last.observed(context, expected.lastRecordHash(), phase, persistence, application);
    var bytes = next.encode(options.limits());
    if (bytes.length > expected.intent.reservedMetadataBytes())
      throw capacity("The observation exceeds its reserved metadata allowance.");
    // A lost acknowledgement can return an already-published exact next record without rewriting
    // it.
    if (actual.sequence() == expected.sequence() + 1
        && actual.lastRecordHash().equals(RecoveryFiles.hash(bytes))) return actual;
    if (actual.sequence() != expected.sequence()
        || !actual.lastRecordHash().equals(expected.lastRecordHash()))
      throw new PolicyRefusal(
          "migration.source_conflict", "The recovery observation changed; reconcile it again.");
    current.run();
    files.writeMetadata(
        expected.operationId(),
        next.sequence(),
        bytes,
        files.materialConfidentiality(expected.operationId(), false),
        current);
    return read(expected.operationId());
  }

  private boolean declarationsMatch(RecoveryRecord record) {
    return record.historyId().equals(source.history().id())
        && record.historyRevision() == source.history().declarationRevision()
        && record.historyDigest().equals(source.history().declarationDigest())
        && record.formatId().equals(source.formatId())
        && record.formatRevision() == source.formatRevision()
        && record.formatDigest().equals(RecoveryRecord.formatDigest(source))
        && record.policy() == options.policy();
  }

  private static boolean transition(MigrationPhase from, MigrationPhase to) {
    if (to == MigrationPhase.PREPARING || from == MigrationPhase.SETTLED) return false;
    if (from == MigrationPhase.PREPARING) return to == MigrationPhase.PREPARED;
    if (to == MigrationPhase.HELD || to == MigrationPhase.CANCELLED) return true;
    return switch (from) {
      case PREPARED -> to == MigrationPhase.WRITE_ENTERED || to == MigrationPhase.SOURCE_CONFIRMED;
      case WRITE_ENTERED -> to == MigrationPhase.SOURCE_CONFIRMED;
      case SOURCE_CONFIRMED ->
          to == MigrationPhase.PUBLICATION_PENDING || to == MigrationPhase.SETTLED;
      case PUBLICATION_PENDING -> to == MigrationPhase.SETTLED;
      case HELD, CANCELLED -> true; // fresh resume admission belongs to the actual owner service
      default -> false;
    };
  }

  private static PolicyRefusal corrupt(String message) {
    return new PolicyRefusal("migration.recovery_corrupt", message, false);
  }

  private static PolicyRefusal capacity(String message) {
    return new PolicyRefusal("migration.capacity", message, false);
  }
}
