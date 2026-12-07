package design.inherent.reform.owner;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.jdi.*;
import com.sun.jdi.event.*;
import com.sun.jdi.request.EventRequest;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Child-JVM faults at actual product calls, with no injected product callbacks or phase replay. */
class MigrationProcessRecoveryTest {
  @TempDir Path root;
  private static final String CHILD = MigrationCrashChild.class.getName();
  private static final String FILES = "design.inherent.reform.storage.RecoveryFiles";

  private static Map<String, String> snapshot(Path root) throws Exception {
    var result = new TreeMap<String, String>();
    try (var files = Files.walk(root)) {
      for (var p : files.filter(Files::isRegularFile).toList())
        result.put(
            root.relativize(p).toString().replace('\\', '/'),
            Base64.getEncoder().encodeToString(Files.readAllBytes(p)));
    }
    return result;
  }

  private static Map<String, String> identities(Path root) throws Exception {
    var result = new TreeMap<String, String>();
    try (var files = Files.walk(root)) {
      for (var path : files.filter(Files::isRegularFile).toList()) {
        var value =
            Files.readAttributes(
                path, java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        result.put(
            root.relativize(path).toString(),
            value.fileKey() + "/" + value.size() + "/" + value.lastModifiedTime());
      }
    }
    return result;
  }

  private static void evidence(String name, Map<String, ?> value) throws Exception {
    Path destination = Path.of(System.getProperty("reform.test.evidence"));
    Files.createDirectories(destination);
    Files.writeString(
        destination.resolve(name + ".json"),
        new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(value) + "\n");
  }

  private String run(Path directory, String mode) throws Exception {
    Path log = directory.resolveSibling(directory.getFileName() + "-" + mode + ".log");
    var process =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx192m",
                "-cp",
                System.getProperty("reform.test.classpath"),
                CHILD,
                directory.toString(),
                mode)
            .redirectErrorStream(true)
            .redirectOutput(log.toFile())
            .start();
    try {
      assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Child timeout " + process.pid());
      assertEquals(0, process.exitValue(), Files.readString(log));
      assertFalse(process.isAlive());
      return Files.readString(log);
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
        assertTrue(process.waitFor(10, TimeUnit.SECONDS));
      }
    }
  }

  private static VirtualMachine launch(Path directory) throws Exception {
    var connector = Bootstrap.virtualMachineManager().defaultConnector();
    var args = connector.defaultArguments();
    args.get("home").setValue(System.getProperty("java.home"));
    args.get("options")
        .setValue("-Xmx192m -cp \"" + System.getProperty("reform.test.classpath") + "\"");
    args.get("main").setValue(CHILD + " \"" + directory + "\" commit");
    args.get("suspend").setValue("true");
    return connector.launch(args);
  }

  private void terminateAt(Path directory, String boundary) throws Exception {
    VirtualMachine vm = launch(directory);
    var process = vm.process();
    try {
      var requests = vm.eventRequestManager();
      String type =
          boundary.startsWith("forced-")
              ? "sun.nio.ch.FileChannelImpl"
              : boundary.startsWith("linked-")
                      || (boundary.endsWith("move") || boundary.equals("after-move-kill"))
                  ? "java.nio.file.Files"
                  : boundary.endsWith("apply") ? CHILD + "$Effect" : FILES;
      String method =
          boundary.startsWith("forced-")
              ? "force"
              : boundary.startsWith("linked-")
                  ? "createLink"
                  : boundary.contains("move")
                      ? "move"
                      : boundary.endsWith("apply") ? "apply" : "writeNew";
      var prepared = requests.createClassPrepareRequest();
      prepared.addClassFilter(type);
      prepared.setSuspendPolicy(EventRequest.SUSPEND_ALL);
      prepared.enable();
      var installed = new HashSet<ReferenceType>();
      for (var loaded : vm.classesByName(type))
        if (loaded.isPrepared()) breakAtMethod(vm, loaded, method, installed);
      vm.resume();
      long started = System.nanoTime();
      long deadline = started + Duration.ofSeconds(25).toNanos();
      long observedEvents = 0;
      String lastEvent = "none";
      while (System.nanoTime() < deadline) {
        var events = vm.eventQueue().remove(1000);
        if (events == null) continue;
        boolean stop = false;
        for (var event : events) {
          observedEvents++;
          lastEvent = event.toString();
          if (event instanceof ClassPrepareEvent ready)
            breakAtMethod(vm, ready.referenceType(), method, installed);
          if (event instanceof BreakpointEvent enter) {
            if (boundary.startsWith("before-")) {
              stop |= matches(directory, boundary, type, method, true);
            } else {
              // Global method events instrument unrelated work even with a class filter. Observe
              // exits only while this exact target call is entered, on its actual calling thread.
              var exit = requests.createMethodExitRequest();
              exit.addClassFilter(type);
              exit.addThreadFilter(enter.thread());
              exit.putProperty("method", enter.location().method());
              exit.setSuspendPolicy(EventRequest.SUSPEND_ALL);
              exit.enable();
            }
          }
          if (event instanceof MethodExitEvent exit
              && exit.method().equals(exit.request().getProperty("method"))) {
            requests.deleteEventRequest(exit.request());
            stop |= matches(directory, boundary, type, method, false);
          }
          if (event instanceof VMDeathEvent || event instanceof VMDisconnectEvent)
            fail(
                "Child ended before "
                    + boundary
                    + ": "
                    + new String(process.getErrorStream().readAllBytes())
                    + new String(process.getInputStream().readAllBytes()));
        }
        if (stop) {
          // Exit the actual owned VM without running Java cleanup or completing the operation.
          var childType = vm.classesByName(CHILD).getFirst();
          var counter = (ObjectReference) childType.getValue(childType.fieldByName("TRANSFORMS"));
          assertEquals(
              1,
              ((IntegerValue) counter.getValue(counter.referenceType().fieldByName("value")))
                  .value());
          if (boundary.equals("after-move-kill")) process.destroyForcibly();
          else vm.exit(77);
          assertTrue(process.waitFor(10, TimeUnit.SECONDS));
          if (!boundary.equals("after-move-kill")) assertEquals(77, process.exitValue());
          else assertNotEquals(0, process.exitValue());
          System.out.println(
              "FAULT "
                  + boundary
                  + " pid="
                  + process.pid()
                  + " exit="
                  + process.exitValue()
                  + " absent="
                  + !process.isAlive()
                  + " elapsedMs="
                  + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                  + " events="
                  + observedEvents);
          assertFalse(process.isAlive());
          return;
        }
        events.resume();
      }
      fail(
          "Boundary not reached: "
              + boundary
              + "; elapsedMs="
              + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
              + "; events="
              + observedEvents
              + "; last="
              + lastEvent
              + "; alive="
              + process.isAlive());
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
        assertTrue(process.waitFor(10, TimeUnit.SECONDS));
      }
      try {
        vm.dispose();
      } catch (VMDisconnectedException ended) {
        /* exact owned process retired */
      }
    }
  }

  private static void breakAtMethod(
      VirtualMachine vm, ReferenceType type, String name, Set<ReferenceType> installed) {
    if (!installed.add(type)) return;
    var methods = type.methodsByName(name);
    assertFalse(methods.isEmpty(), type.name() + "." + name);
    for (var method : methods) {
      assertFalse(method.isNative() || method.isAbstract(), method.toString());
      var breakpoint = vm.eventRequestManager().createBreakpointRequest(method.location());
      breakpoint.setSuspendPolicy(EventRequest.SUSPEND_ALL);
      breakpoint.enable();
    }
  }

  private static boolean matches(
      Path root, String boundary, String type, String method, boolean entry) throws Exception {
    if (boundary.equals("before-move"))
      return entry && type.equals("java.nio.file.Files") && method.equals("move");
    if (boundary.equals("after-move") || boundary.equals("after-move-kill"))
      return !entry && type.equals("java.nio.file.Files") && method.equals("move");
    if (boundary.equals("before-apply"))
      return entry && type.endsWith("$Effect") && method.equals("apply");
    if (boundary.equals("after-apply"))
      return !entry && type.endsWith("$Effect") && method.equals("apply");
    boolean partial = boundary.startsWith("forced-") || boundary.startsWith("linked-");
    if (partial) {
      boolean atBoundary =
          boundary.startsWith("forced-")
              ? !entry && type.equals("sun.nio.ch.FileChannelImpl") && method.equals("force")
              : !entry && type.equals("java.nio.file.Files") && method.equals("createLink");
      if (!atBoundary) return false;
      String selected = boundary.substring(boundary.indexOf('-') + 1);
      var files = snapshot(root);
      if (selected.equals("source"))
        return files.keySet().stream().anyMatch(p -> p.endsWith(".reform.tmp"));
      if (selected.equals("original") || selected.equals("target"))
        return files.keySet().stream()
                .anyMatch(p -> p.contains("/." + selected + ".bin.") && p.endsWith(".pending"))
            && (!boundary.startsWith("linked-")
                || files.keySet().stream().anyMatch(p -> p.endsWith("/" + selected + ".bin")));
      return files.entrySet().stream()
          .filter(e -> e.getKey().endsWith(".pending"))
          .map(
              e ->
                  new String(
                      Base64.getDecoder().decode(e.getValue()),
                      java.nio.charset.StandardCharsets.UTF_8))
          .anyMatch(text -> text.contains("\"phase\":\"" + selected + "\""));
    }
    if (!type.equals(FILES) || entry || !method.equals("writeNew")) return false;
    var files = snapshot(root);
    if (boundary.equals("original"))
      return files.keySet().stream().anyMatch(p -> p.endsWith("/original.bin"))
          && files.keySet().stream().noneMatch(p -> p.endsWith("/target.bin"));
    if (boundary.equals("target"))
      return files.keySet().stream().anyMatch(p -> p.endsWith("/target.bin"))
          && files.keySet().stream().noneMatch(p -> p.endsWith("/intent.json"));
    return files.entrySet().stream()
        .filter(e -> e.getKey().endsWith(".json") && !e.getKey().equals("settings.json"))
        .map(
            e ->
                new String(
                    Base64.getDecoder().decode(e.getValue()),
                    java.nio.charset.StandardCharsets.UTF_8))
        .anyMatch(text -> text.contains("\"phase\":\"" + boundary + "\""));
  }

  @Test
  void interruptedOriginalOwnerReconcilesAndResumesInFreshProcesses() throws Exception {
    for (String boundary :
        List.of(
            "original",
            "target",
            "PREPARING",
            "PREPARED",
            "WRITE_ENTERED",
            "before-move",
            "after-move",
            "SOURCE_CONFIRMED",
            "PUBLICATION_PENDING",
            "before-apply",
            "after-apply",
            "SETTLED")) {
      checkBoundary(boundary);
    }
  }

  private void checkBoundary(String boundary) throws Exception {
    Path directory = Files.createDirectory(root.resolve(boundary));
    Files.writeString(directory.resolve("settings.json"), MigrationCrashChild.ORIGINAL);
    terminateAt(directory, boundary);
    System.out.println("TERMINATED " + boundary);
    var before = snapshot(directory);
    var identity = identities(directory);
    String read = run(directory, "inspect");
    assertEquals(before, snapshot(directory), "Read-only reconciliation: " + boundary);
    assertEquals(identity, identities(directory), "Read-only file identities: " + boundary);
    String resumed = "HELD";
    if (List.of("original", "target").contains(boundary)
        || boundary.startsWith("linked-")
        || boundary.startsWith("forced-") && !boundary.equals("forced-source")) {
      assertTrue(read.contains("HOLD transforms=0"), read);
      assertFalse(read.contains("RESUME"));
    } else {
      resumed = run(directory, "resume");
      assertTrue(resumed.contains("DONE transforms=0"), boundary + " " + resumed);
      var value =
          com.google.gson.JsonParser.parseString(
                  Files.readString(directory.resolve("settings.json")))
              .getAsJsonObject();
      assertEquals(2, value.get("schemaVersion").getAsInt());
      assertEquals(5, value.get("values").getAsInt());
      var after = snapshot(directory);
      for (var item : before.entrySet())
        if (item.getKey().startsWith(".reform-recovery/"))
          assertEquals(
              item.getValue(),
              after.get(item.getKey()),
              "Immutable prior material: " + item.getKey());
    }
    evidence(
        boundary,
        Map.of(
            "boundary",
            boundary,
            "java",
            System.getProperty("java.version"),
            "beforeFiles",
            before,
            "afterFiles",
            snapshot(directory),
            "readOnlyIdentity",
            identity,
            "read",
            read,
            "resume",
            resumed));
  }

  @Test
  void forcedAndUnacknowledgedRecoveryPublicationsRemainHeld() throws Exception {
    for (String phase :
        List.of(
            "original",
            "target",
            "PREPARING",
            "PREPARED",
            "WRITE_ENTERED",
            "SOURCE_CONFIRMED",
            "PUBLICATION_PENDING",
            "SETTLED"))
      for (String edge : List.of("forced-", "linked-")) checkBoundary(edge + phase);
  }

  @Test
  void forcedSourceAndActualOsKillRecoverWithoutReplacingOperationIdentity() throws Exception {
    checkBoundary("forced-source");
    checkBoundary("after-move-kill");
  }

  @Test
  void freshAuthorityAndExternalConflictsCannotReuseOldApproval() throws Exception {
    Path directory = Files.createDirectory(root.resolve("fresh-authority"));
    Files.writeString(directory.resolve("settings.json"), MigrationCrashChild.ORIGINAL);
    terminateAt(directory, "WRITE_ENTERED");
    var before = snapshot(directory);
    assertTrue(run(directory, "deny").contains("DENIED"));
    assertEquals(before, snapshot(directory));
    Files.writeString(directory.resolve("settings.json"), "{\"schemaVersion\":2,\"values\":91}");
    var external = snapshot(directory);
    String other = run(directory, "inspect");
    assertTrue(other.contains("RELATION OTHER"), other);
    assertEquals(external, snapshot(directory));
    Files.delete(directory.resolve("settings.json"));
    var missing = snapshot(directory);
    String absent = run(directory, "inspect");
    assertTrue(absent.contains("RELATION MISSING"), absent);
    assertEquals(missing, snapshot(directory));
    Files.createDirectory(directory.resolve("settings.json"));
    var unreadableBefore = snapshot(directory);
    String unreadable = run(directory, "inspect");
    assertTrue(unreadable.contains("RELATION UNAVAILABLE"), unreadable);
    assertTrue(unreadable.contains("HISTORY_DISCOVERED 1"), unreadable);
    assertTrue(Files.isDirectory(directory.resolve("settings.json")));
    assertEquals(unreadableBefore, snapshot(directory));
    evidence(
        "fresh-authority",
        Map.of(
            "deniedBefore",
            before,
            "other",
            other,
            "external",
            external,
            "missing",
            missing,
            "absent",
            absent,
            "unreadableBefore",
            unreadableBefore,
            "unreadable",
            unreadable));
  }

  @Test
  void conflictingRecoveryPublicationReturnsAnAttributablePartialReceipt() throws Exception {
    Path directory = Files.createDirectory(root.resolve("preparation-conflict"));
    Files.writeString(directory.resolve("settings.json"), MigrationCrashChild.ORIGINAL);
    var vm = launch(directory);
    var process = vm.process();
    try {
      var requests = vm.eventRequestManager();
      var prepared = requests.createClassPrepareRequest();
      prepared.addClassFilter(FILES);
      prepared.setSuspendPolicy(EventRequest.SUSPEND_ALL);
      prepared.enable();
      var installed = new HashSet<ReferenceType>();
      for (var loaded : vm.classesByName(FILES))
        if (loaded.isPrepared()) breakAtMethod(vm, loaded, "writeMetadata", installed);
      vm.resume();
      Path conflict = null;
      long deadline = System.nanoTime() + Duration.ofSeconds(25).toNanos();
      while (conflict == null && System.nanoTime() < deadline) {
        var events = vm.eventQueue().remove(1000);
        if (events == null) continue;
        for (var event : events) {
          if (event instanceof ClassPrepareEvent ready)
            breakAtMethod(vm, ready.referenceType(), "writeMetadata", installed);
          if (event instanceof BreakpointEvent) {
            var files = snapshot(directory);
            var original =
                files.keySet().stream()
                    .filter(name -> name.endsWith("/original.bin"))
                    .findFirst()
                    .orElseThrow();
            conflict = directory.resolve(original).getParent().resolve("intent.json");
            Files.writeString(conflict, "foreign metadata", StandardOpenOption.CREATE_NEW);
            requests.breakpointRequests().forEach(EventRequest::disable);
            prepared.disable();
          }
        }
        events.resume();
      }
      assertNotNull(conflict, "Creation boundary was not observed");
      assertTrue(process.waitFor(30, TimeUnit.SECONDS));
      String output =
          new String(process.getInputStream().readAllBytes())
              + new String(process.getErrorStream().readAllBytes());
      assertEquals(0, process.exitValue(), output);
      assertFalse(process.isAlive());
      assertTrue(output.contains("REFUSED"), output);
      assertTrue(output.contains("material=INCOMPLETE"), output);
      assertEquals("foreign metadata", Files.readString(conflict));
      assertEquals(
          MigrationCrashChild.ORIGINAL, Files.readString(directory.resolve("settings.json")));
      var before = snapshot(directory);
      assertTrue(run(directory, "inspect").contains("HOLD transforms=0"));
      assertEquals(before, snapshot(directory));
      evidence(
          "preparation-conflict",
          Map.of(
              "output",
              output,
              "files",
              before,
              "pid",
              process.pid(),
              "exit",
              process.exitValue()));
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
        assertTrue(process.waitFor(10, TimeUnit.SECONDS));
      }
      try {
        vm.dispose();
      } catch (VMDisconnectedException closed) {
        /* exact owned process retired */
      }
    }
  }
}
