package example.reform.platform;

import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.configuration.ServerSettings;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.zip.ZipFile;

/** Verification-only archive identities from actual loader roots, not echoed Maven input hashes. */
final class PlatformRuntimeArtifacts {
  private static final Map<String, String> WITNESSES =
      Map.of(
          "reform", "design/inherent/reform/minecraft/configuration/ServerSettings.class",
          "jei", "mezz/jei/api/IModPlugin.class",
          "emi", "dev/emi/emi/api/EmiApi.class");

  private PlatformRuntimeArtifacts() {}

  static JsonObject capture(Map<String, Path> roots) throws Exception {
    if (!roots.containsKey("reform"))
      throw new IllegalStateException("Missing library loader root");
    var result = new JsonObject();
    for (var entry : roots.entrySet()) {
      var archive = entry.getValue().toRealPath();
      if (!Files.isRegularFile(archive))
        throw new IllegalStateException("Runtime mod is not a packaged archive: " + archive);
      long size = Files.size(archive);
      if (size <= 0 || size > 64L * 1024 * 1024)
        throw new IllegalStateException("Runtime archive exceeds fixture allowance: " + archive);
      var fact = new JsonObject();
      fact.addProperty("path", archive.toString());
      fact.addProperty("bytes", size);
      try (var input = Files.newInputStream(archive)) {
        fact.addProperty("sha256", hash(input, 64L * 1024 * 1024));
      }
      var witness = WITNESSES.get(entry.getKey());
      if (witness == null) throw new IllegalArgumentException("Unadmitted runtime witness");
      String packaged;
      try (var zip = new ZipFile(archive.toFile())) {
        var member = zip.getEntry(witness);
        if (member == null) throw new IllegalStateException("Runtime archive lacks " + witness);
        try (var input = zip.getInputStream(member)) {
          packaged = hash(input, 4L * 1024 * 1024);
        }
      }
      var resource =
          entry.getKey().equals("reform")
              ? ServerSettings.class.getResource("ServerSettings.class")
              : PlatformRuntimeArtifacts.class.getClassLoader().getResource(witness);
      if (resource == null) throw new IllegalStateException("Missing runtime resource " + witness);
      try (var input = resource.openStream()) {
        if (!packaged.equals(hash(input, 4L * 1024 * 1024)))
          throw new IllegalStateException("Loader archive and class resource differ: " + witness);
      }
      fact.addProperty("witness", witness);
      fact.addProperty("witnessSha256", packaged);
      fact.addProperty("resource", resource.toString());
      fact.addProperty("resourceMatchesArchive", true);
      if (entry.getKey().equals("reform")) {
        var core = new JsonObject();
        try (var zip = new ZipFile(archive.toFile())) {
          for (var name :
              java.util.List.of(
                  "UiScope",
                  "UiTimeLane",
                  "UiTimeTransport",
                  "UiTimeLanePoint",
                  "UiTimeLanePoint$Binding",
                  "UiTimeLane$Frame",
                  "UiOperations",
                  "UiInspectionSnapshot",
                  "UiInspectionSnapshot$Metadata")) {
            var path = "design/inherent/reform/presentation/ui/" + name + ".class";
            var member = zip.getEntry(path);
            if (member == null) continue; // An older admitted library may not have this API.
            String expected;
            try (var input = zip.getInputStream(member)) {
              expected = hash(input, 4L * 1024 * 1024);
            }
            var loaded = ServerSettings.class.getResource("/" + path);
            if (loaded == null)
              throw new IllegalStateException("Missing owned core resource " + path);
            try (var input = loaded.openStream()) {
              if (!expected.equals(hash(input, 4L * 1024 * 1024)))
                throw new IllegalStateException(
                    "Loader archive and owned core resource differ: " + path);
            }
            var row = new JsonObject();
            row.addProperty("sha256", expected);
            row.addProperty("resource", loaded.toString());
            row.addProperty("resourceMatchesArchive", true);
            core.add(path, row);
          }
        }
        fact.add("inspectionCore", core);
        try (var zip = new ZipFile(archive.toFile())) {
          for (var witnessed :
              java.util.Map.ofEntries(
                      java.util.Map.entry(
                          "inspectionPanel",
                          "design/inherent/reform/minecraft/client/ClientUiInspector.class"),
                      java.util.Map.entry(
                          "workflowHost",
                          "design/inherent/reform/minecraft/client/ClientEditingWorkflow.class"),
                      java.util.Map.entry(
                          "laneParts",
                          "design/inherent/reform/minecraft/client/ui/TimeLaneParts.class"),
                      java.util.Map.entry(
                          "laneWidget",
                          "design/inherent/reform/minecraft/client/TimeLaneWidget.class"),
                      java.util.Map.entry(
                          "transportWidget",
                          "design/inherent/reform/minecraft/client/TimeTransportWidget.class"),
                      java.util.Map.entry(
                          "transportParts",
                          "design/inherent/reform/minecraft/client/ui/TimeTransportParts.class"),
                      java.util.Map.entry(
                          "laneModel", "design/inherent/reform/authoring/TimeLane.class"),
                      java.util.Map.entry(
                          "themeValues", "design/inherent/reform/presentation/ThemeValues.class"),
                      java.util.Map.entry(
                          "nativeCanvas",
                          "design/inherent/reform/minecraft/client/NativeCanvas.class"),
                      java.util.Map.entry(
                          "pointEntry",
                          "design/inherent/reform/presentation/ui/UiTimeLanePointEntry.class"),
                      java.util.Map.entry(
                          "textBuffer",
                          "design/inherent/reform/presentation/ui/UiTextBuffer.class"),
                      java.util.Map.entry(
                          "controlledTextInput",
                          "design/inherent/reform/minecraft/client/NativeControlledTextInput.class"),
                      java.util.Map.entry(
                          "lanePicker",
                          "design/inherent/reform/minecraft/client/TimeLanePicker.class"))
                  .entrySet()) {
            var panelPath = witnessed.getValue();
            var member = zip.getEntry(panelPath);
            if (member != null) {
              String expected;
              try (var input = zip.getInputStream(member)) {
                expected = hash(input, 4L * 1024 * 1024);
              }
              var loaded = ServerSettings.class.getResource("/" + panelPath);
              if (loaded == null)
                throw new IllegalStateException("Missing owned inspector resource");
              try (var input = loaded.openStream()) {
                if (!expected.equals(hash(input, 4L * 1024 * 1024)))
                  throw new IllegalStateException("Loader archive and inspector resource differ");
              }
              var row = new JsonObject();
              row.addProperty("member", panelPath);
              row.addProperty("sha256", expected);
              row.addProperty("resource", loaded.toString());
              row.addProperty("resourceMatchesArchive", true);
              fact.add(witnessed.getKey(), row);
            }
          }
        }
      }
      result.add(entry.getKey(), fact);
    }
    return result;
  }

  private static String hash(InputStream input, long allowance) throws Exception {
    var digest = MessageDigest.getInstance("SHA-256");
    var buffer = new byte[8192];
    long total = 0;
    for (int count; (count = input.read(buffer)) != -1; ) {
      total += count;
      if (total > allowance)
        throw new IllegalStateException("Runtime identity input exceeds bound");
      digest.update(buffer, 0, count);
    }
    return HexFormat.of().formatHex(digest.digest());
  }
}
