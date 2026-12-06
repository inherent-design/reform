package design.inherent.reform.storage;

import design.inherent.reform.migration.MigrationOptions;
import design.inherent.reform.owner.PolicyRefusal;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Fixed recovery-area file operations. It never writes the configuration source. */
final class RecoveryFiles {
  record Confidentiality(
      Set<PosixFilePermission> posix,
      List<AclEntry> acl,
      UserPrincipal owner,
      GroupPrincipal group) {
    Confidentiality {
      posix = posix == null ? null : Set.copyOf(posix);
      acl = acl == null ? null : List.copyOf(acl);
      Objects.requireNonNull(owner);
      if (posix == null && acl == null)
        throw new IllegalArgumentException("No file confidentiality policy");
      if (posix != null) Objects.requireNonNull(group);
    }

    FileAttribute<?>[] attributes(boolean directory, boolean material) {
      if (posix != null)
        return new FileAttribute<?>[] {
          PosixFilePermissions.asFileAttribute(
              material
                  ? PosixFilePermissions.fromString("rw-------")
                  : PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"))
        };
      var entries =
          material
              ? acl
              : List.of(
                  AclEntry.newBuilder()
                      .setType(AclEntryType.ALLOW)
                      .setPrincipal(owner)
                      .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                      .build());
      return new FileAttribute<?>[] {
        new FileAttribute<List<AclEntry>>() {
          public String name() {
            return "acl:acl";
          }

          public List<AclEntry> value() {
            return entries;
          }
        }
      };
    }

    void preserveMaterial(Path path) throws IOException {
      if (posix != null) {
        var view =
            Files.getFileAttributeView(
                path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null)
          throw new IOException("Recovery filesystem cannot retain POSIX source permissions");
        var before = view.readAttributes();
        if (!before.group().equals(group)) view.setGroup(group);
        if (!before.owner().equals(owner)) view.setOwner(owner);
        view.setPermissions(posix);
        var actual = view.readAttributes();
        if (!actual.owner().equals(owner)
            || !actual.group().equals(group)
            || !actual.permissions().equals(posix))
          throw new IOException("Recovery source permissions were not retained");
      } else {
        var view =
            Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) throw new IOException("Recovery filesystem cannot retain source ACLs");
        if (!view.getOwner().equals(owner)) view.setOwner(owner);
        view.setAcl(acl);
        if (!view.getOwner().equals(owner) || !view.getAcl().equals(acl))
          throw new IOException("Recovery source ACLs were not retained");
      }
    }

    String digest() {
      var declared = new com.google.gson.JsonArray();
      declared.add(posix != null ? "posix" : "acl");
      declared.add(owner.getName());
      if (posix != null) {
        declared.add(group.getName());
        var permissions = new com.google.gson.JsonArray();
        posix.stream().map(Enum::name).sorted().forEach(permissions::add);
        declared.add(permissions);
      } else {
        for (var entry : acl) {
          var tuple = new com.google.gson.JsonArray();
          tuple.add(entry.principal().getName());
          tuple.add(entry.type().name());
          var permissions = new com.google.gson.JsonArray();
          entry.permissions().stream().map(Enum::name).sorted().forEach(permissions::add);
          tuple.add(permissions);
          var flags = new com.google.gson.JsonArray();
          entry.flags().stream().map(Enum::name).sorted().forEach(flags::add);
          tuple.add(flags);
          declared.add(tuple);
        }
      }
      return hash(declared.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
  }

  private final VersionedSource<?> source;
  private final MigrationOptions options;
  private final String sourceKey;

  RecoveryFiles(VersionedSource<?> source, String rootRole, MigrationOptions options) {
    this.source = Objects.requireNonNull(source);
    this.options = Objects.requireNonNull(options);
    if (!Set.of("live-settings", "startup-choices", "world-defaults", "staged-settings")
        .contains(rootRole))
      throw new IllegalArgumentException("Expected an actual settings owner role");
    sourceKey =
        hash(
            (source.schema().id().namespace()
                    + "\n"
                    + rootRole
                    + "\n"
                    + String.join("/", source.binding().segments()))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  String sourceKey() {
    return sourceKey;
  }

  /** A logical per-source reservation, with a separate current filesystem-space check. */
  long reserve(long retainedBytes, int settled, int unresolved, int originalBytes, int targetBytes)
      throws IOException {
    if (retainedBytes < 0 || settled < 0 || unresolved < 0 || originalBytes < 0 || targetBytes < 0)
      throw new IllegalArgumentException("Invalid recovery inventory");
    long reservation =
        Math.addExact(
            Math.addExact((long) originalBytes, targetBytes),
            Math.multiplyExact(
                (long) options.limits().maximumStateRecords() + 1,
                options.limits().maximumMetadataBytes()));
    if (unresolved != 0
        || settled >= options.retention().maximumSettledPoints()
        || reservation > options.retention().maximumBytes() - retainedBytes)
      throw new PolicyRefusal(
          "migration.capacity",
          "Recovery history has no room for this complete operation. Preserve or export required history before separately selected maintenance.");
    regularDirectory(source.binding().root());
    if (Files.getFileStore(source.binding().root()).getUsableSpace()
        < Math.addExact(reservation, targetBytes))
      throw new PolicyRefusal(
          "migration.capacity",
          "The source filesystem has insufficient space for recovery and replacement.");
    return reservation;
  }

  Confidentiality confidentiality() throws IOException {
    regularDirectory(source.binding().root());
    // Re-admit each actual source parent through the original binding rules.
    source
        .binding()
        .parent(false, source.store().sourceDirectoryEntryLimit())
        .orElseThrow(() -> new IOException("Source parent is absent"));
    var path = source.binding().path();
    return confidentialityAt(path);
  }

  Confidentiality materialConfidentiality(UUID operation, boolean target) throws IOException {
    var directory =
        operationDirectory(operation, false, null, () -> {})
            .orElseThrow(() -> corrupt("Recovery operation is absent"));
    return confidentialityAt(directory.resolve(target ? "target.bin" : "original.bin"));
  }

  private static Confidentiality confidentialityAt(Path path) throws IOException {
    var attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    if (!attrs.isRegularFile() || attrs.isSymbolicLink())
      throw new IOException("Recovery requires a regular source");
    var posix =
        Files.getFileAttributeView(path, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
    if (posix != null) {
      var actual = posix.readAttributes();
      return new Confidentiality(actual.permissions(), null, actual.owner(), actual.group());
    }
    var acl =
        Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
    if (acl == null)
      throw new IOException("This filesystem cannot preserve source confidentiality");
    return new Confidentiality(null, acl.getAcl(), acl.getOwner(), null);
  }

  void writeMaterial(
      UUID operation,
      VersionedSource.Prepared<?> prepared,
      Confidentiality confidentiality,
      Runnable current)
      throws IOException {
    if (!source.owns(prepared) || !prepared.original().present())
      throw new PolicyRefusal(
          "migration.foreign_plan", "Recovery material must belong to this existing source.");
    writeMaterial(
        operation,
        prepared.original().text().orElseThrow(),
        prepared.targetText(),
        confidentiality,
        current);
  }

  void writeMaterial(
      UUID operation,
      String original,
      String target,
      Confidentiality confidentiality,
      Runnable current)
      throws IOException {
    writeNew(
        operation,
        "original.bin",
        original.getBytes(java.nio.charset.StandardCharsets.UTF_8),
        confidentiality,
        true,
        current);
    writeNew(
        operation,
        "target.bin",
        target.getBytes(java.nio.charset.StandardCharsets.UTF_8),
        confidentiality,
        true,
        current);
  }

  void writeMetadata(
      UUID operation, int sequence, byte[] bytes, Confidentiality confidentiality, Runnable current)
      throws IOException {
    if (sequence < 0 || sequence > options.limits().maximumStateRecords())
      throw new PolicyRefusal("migration.capacity", "Recovery journal state admission is full.");
    if (bytes.length < 1 || bytes.length > options.limits().maximumMetadataBytes())
      throw new PolicyRefusal("migration.capacity", "Recovery metadata exceeds its byte limit.");
    writeNew(
        operation,
        sequence == 0 ? "intent.json" : String.format(Locale.ROOT, "state-%03d.json", sequence),
        bytes,
        confidentiality,
        false,
        current);
  }

  byte[] readMaterial(UUID operation, boolean target) throws IOException {
    return read(
        operation,
        target ? "target.bin" : "original.bin",
        Math.min(source.store().sourceByteLimit(), (int) options.retention().maximumBytes()));
  }

  byte[] readMetadata(UUID operation, int sequence) throws IOException {
    if (sequence < 0 || sequence > options.limits().maximumStateRecords())
      throw new IOException("Recovery sequence is outside its admission");
    return read(
        operation,
        sequence == 0 ? "intent.json" : String.format(Locale.ROOT, "state-%03d.json", sequence),
        options.limits().maximumMetadataBytes());
  }

  List<UUID> operations() throws IOException {
    var root = sourceDirectory(false, null, () -> {});
    if (root.isEmpty()) return List.of();
    var result = new ArrayList<UUID>();
    try (var entries = Files.newDirectoryStream(root.orElseThrow())) {
      for (var entry : entries) {
        if (result.size() >= 9) throw corrupt("Recovery operation count exceeds its admission");
        final UUID id;
        try {
          id = UUID.fromString(entry.getFileName().toString());
        } catch (IllegalArgumentException invalid) {
          throw corrupt("Unrecognized recovery entry");
        }
        if (!id.toString().equals(entry.getFileName().toString()))
          throw corrupt("Noncanonical recovery identity");
        regularDirectory(entry);
        result.add(id);
      }
    }
    result.sort(Comparator.comparing(UUID::toString));
    return List.copyOf(result);
  }

  Set<String> entries(UUID operation) throws IOException {
    var directory =
        operationDirectory(operation, false, null, () -> {})
            .orElseThrow(() -> corrupt("Recovery operation is absent"));
    var result = new TreeSet<String>();
    try (var entries = Files.newDirectoryStream(directory)) {
      for (var entry : entries) {
        if (result.size() >= options.limits().maximumStateRecords() + 3)
          throw corrupt("Recovery file count exceeds its admission");
        String name = entry.getFileName().toString();
        if (!name.equals("original.bin")
            && !name.equals("target.bin")
            && !name.equals("intent.json")
            && !name.matches("state-0[0-9]{2}\\.json")) throw corrupt("Unrecognized recovery file");
        var attrs =
            Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isRegularFile() || attrs.isSymbolicLink())
          throw corrupt("Recovery files must be regular");
        result.add(name);
      }
    }
    return Collections.unmodifiableSet(result);
  }

  long byteCount(UUID operation) throws IOException {
    var names = entries(operation);
    var directory =
        operationDirectory(operation, false, null, () -> {})
            .orElseThrow(() -> corrupt("Recovery operation is absent"));
    long total = 0;
    for (var name : names) {
      var attrs =
          Files.readAttributes(
              directory.resolve(name), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      long limit =
          name.endsWith(".bin")
              ? Math.min(source.store().sourceByteLimit(), options.retention().maximumBytes())
              : options.limits().maximumMetadataBytes();
      if (!attrs.isRegularFile() || attrs.isSymbolicLink() || attrs.size() > limit)
        throw corrupt("Recovery file exceeds its regular-file admission");
      total = Math.addExact(total, attrs.size());
      if (total > options.retention().maximumBytes())
        throw new PolicyRefusal(
            "migration.capacity", "Recovery material exceeds the source history byte limit.");
    }
    return total;
  }

  private byte[] read(UUID operation, String name, int maximumBytes) throws IOException {
    var directory =
        operationDirectory(operation, false, null, () -> {})
            .orElseThrow(() -> corrupt("Recovery operation is absent"));
    return NativeFile.read(directory.resolve(name), maximumBytes).copyBytes();
  }

  private void writeNew(
      UUID operation,
      String name,
      byte[] bytes,
      Confidentiality confidentiality,
      boolean material,
      Runnable current)
      throws IOException {
    bytes = bytes.clone();
    Objects.requireNonNull(current).run();
    var directory = operationDirectory(operation, true, confidentiality, current).orElseThrow();
    Path destination = directory.resolve(name);
    portableCollision(directory, name, options.limits().maximumStateRecords() + 3, true);
    if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
      if (!Arrays.equals(read(operation, name, Math.max(1, bytes.length)), bytes))
        throw corrupt("Conflicting immutable recovery publication");
      return;
    }
    current.run();
    Path temporary =
        Files.createTempFile(
            directory, "." + name + ".", ".pending", confidentiality.attributes(false, material));
    // A failed publication retains its partial material. It is never silently reset on a retry.
    try (var output =
        FileChannel.open(temporary, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
      var buffer = ByteBuffer.wrap(bytes);
      while (buffer.hasRemaining()) output.write(buffer);
      if (material) confidentiality.preserveMaterial(temporary);
      output.force(true);
    }
    current.run();
    try {
      Files.createLink(destination, temporary);
    } catch (FileAlreadyExistsException duplicate) {
      if (!Arrays.equals(read(operation, name, Math.max(1, bytes.length)), bytes))
        throw corrupt("Conflicting immutable recovery publication");
    } catch (UnsupportedOperationException unsupported) {
      throw new IOException("This filesystem cannot publish immutable recovery files", unsupported);
    }
    if (!Arrays.equals(read(operation, name, Math.max(1, bytes.length)), bytes))
      throw corrupt("Recovery publication readback disagrees");
    current.run();
    Files.delete(temporary);
  }

  private Optional<Path> sourceDirectory(
      boolean create, Confidentiality confidentiality, Runnable current) throws IOException {
    regularDirectory(source.binding().root());
    Path parent = source.binding().root();
    for (String name : List.of(".reform-recovery", sourceKey)) {
      var next = parent.resolve(name);
      portableCollision(
          parent,
          name,
          parent.equals(source.binding().root())
              ? Math.min(4096, source.store().sourceDirectoryEntryLimit())
              : 4096,
          create);
      if (create && Files.notExists(next, LinkOption.NOFOLLOW_LINKS)) {
        current.run();
        try {
          Files.createDirectory(
              next, Objects.requireNonNull(confidentiality).attributes(true, false));
        } catch (FileAlreadyExistsException competing) {
          /* Re-admit the actual directory below. */
        }
      } else if (Files.notExists(next, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
      regularDirectory(next);
      parent = next;
    }
    return Optional.of(parent);
  }

  private Optional<Path> operationDirectory(
      UUID operation, boolean create, Confidentiality confidentiality, Runnable current)
      throws IOException {
    Objects.requireNonNull(operation);
    var sourceRoot = sourceDirectory(create, confidentiality, current);
    if (sourceRoot.isEmpty()) return Optional.empty();
    var result = sourceRoot.orElseThrow().resolve(operation.toString());
    portableCollision(sourceRoot.orElseThrow(), operation.toString(), 9, create);
    if (create && Files.notExists(result, LinkOption.NOFOLLOW_LINKS)) {
      current.run();
      try {
        Files.createDirectory(
            result, Objects.requireNonNull(confidentiality).attributes(true, false));
      } catch (FileAlreadyExistsException competing) {
        /* Re-admit the actual directory below. */
      }
    } else if (Files.notExists(result, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
    regularDirectory(result);
    return Optional.of(result);
  }

  private static void regularDirectory(Path path) throws IOException {
    if (Files.isSymbolicLink(path) || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
      throw new IOException("Recovery requires regular admitted directories");
  }

  private static void portableCollision(Path directory, String expected, int limit, boolean create)
      throws IOException {
    int count = 0;
    boolean present = false;
    try (var entries = Files.newDirectoryStream(directory)) {
      for (var entry : entries) {
        if (++count > limit)
          throw new PolicyRefusal(
              "migration.capacity", "Recovery parent exceeds its entry admission.");
        var name = entry.getFileName().toString();
        if (name.equals(expected)) present = true;
        if (!name.equals(expected) && name.equalsIgnoreCase(expected))
          throw new IOException("Recovery names collide on a case-insensitive filesystem");
      }
    }
    if (create && !present && count >= limit)
      throw new PolicyRefusal(
          "migration.capacity", "The recovery parent has no room for another entry.");
  }

  static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException unavailable) {
      throw new IllegalStateException("SHA-256 is required", unavailable);
    }
  }

  private static IOException corrupt(String message) {
    return new IOException(message);
  }
}
