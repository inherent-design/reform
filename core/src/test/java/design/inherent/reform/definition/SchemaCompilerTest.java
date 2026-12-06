package design.inherent.reform.definition;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SchemaCompilerTest {
  @TempDir Path output;

  private static final String HEADER =
      "package actualcaller;\n"
          + "import design.inherent.reform.definition.*;\n"
          + "import design.inherent.reform.value.ValueTypes;\n";

  @Test
  void ordinaryCallerCompilesAgainstTheActualEngineClasses() throws Exception {
    assertTrue(
        compile(
            "Good",
            HEADER
                + "public final class Good {\n"
                + "public record Options(int distance) {}\n"
                + "static final Schema<Options> SETTINGS = Schema.record(\"caller:options\", Options.class)"
                + ".schemaVersion(1).defaults(new Options(4)).field(\"distance\",ValueTypes.integer(1,10)).build();\n"
                + "static final FieldRef<Options,Integer> DISTANCE = SETTINGS.field(\"distance\",Integer.class);\n"
                + "}\n"));
  }

  @Test
  void wrongCarriersNonRecordsAndForgedFieldsDoNotCompile() throws Exception {
    String[] bad = {
      "FieldRef<Options,String> bad = schema.field(\"distance\", Integer.class);",
      "Object bad = Schema.record(\"caller:bad\", String.class);",
      "Object bad = new FieldRef<>(schema, FieldPath.ROOT, ValueTypes.integer(1,10));",
      "Schema<Other> bad = Schema.record(\"caller:options\", Options.class).schemaVersion(1).defaults(new Options(2)).build();"
    };
    for (int i = 0; i < bad.length; i++) {
      var name = "Bad" + i;
      assertFalse(
          compile(
              name,
              HEADER
                  + "public final class "
                  + name
                  + " {\n"
                  + "public record Options(int distance) {} public record Other(int distance) {}\n"
                  + "void check(Schema<Options> schema) { "
                  + bad[i]
                  + " }\n}\n"),
          bad[i]);
    }
  }

  @Test
  void historyCallerUsesTypedStepTargetsWithoutUncheckedFactories() throws Exception {
    assertTrue(
        compile(
            "HistoryGood",
            HEADER
                + "import design.inherent.reform.migration.*;\n"
                + "public final class HistoryGood {\n"
                + "public record Before(int amount) {} public record After(int count) {}\n"
                + "SchemaHistory<After> history(Schema<Before> before, Schema<After> after) {\n"
                + "return SchemaHistory.current(after,DocumentId.parse(\"caller:history\"),1)"
                + ".stepValues(before,after,DocumentId.parse(\"caller:upgrade\"),1,"
                + "value -> new After(value.amount())).build();\n}\n}\n"));
  }

  @Test
  void wrongTransformCarriersAndForgedMigrationValuesDoNotCompile() throws Exception {
    String[] bad = {
      "SchemaHistory.current(after,id,1).stepValues(before,after,id,1,value -> new Before(value.amount()));",
      "SchemaHistory.current(after,id,1).step(before,after,id,1,(input,target) -> input.value());",
      "MigrationTransform<After,Before> reversed = (input,target) -> target.decodeValues(\"{}\"); SchemaHistory.current(after,id,1).step(before,after,id,1,reversed);",
      "Object forged = new MigrationInput<Before>();",
      "Object forged = new MigrationTarget<After>();",
      "Object forged = new MigratedValue<After>();"
    };
    for (int i = 0; i < bad.length; i++) {
      var name = "BadHistory" + i;
      assertFalse(
          compile(
              name,
              HEADER
                  + "import design.inherent.reform.migration.*;\n"
                  + "public final class "
                  + name
                  + " {\n"
                  + "public record Before(int amount) {} public record After(int count) {}\n"
                  + "void check(Schema<Before> before, Schema<After> after, DocumentId id) {"
                  + bad[i]
                  + "}\n}\n"),
          bad[i]);
    }
  }

  private boolean compile(String name, String source) throws Exception {
    var compiler = ToolProvider.getSystemJavaCompiler();
    assertNotNull(compiler, "Core verification uses the configured JDK, not a JRE");
    var diagnostics = new DiagnosticCollector<JavaFileObject>();
    var classpath =
        String.join(
            java.io.File.pathSeparator,
            location(Schema.class),
            location(Codec.class),
            location(JsonElement.class));
    var unit =
        new SimpleJavaFileObject(
            URI.create("string:///actualcaller/" + name + ".java"), JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
          }
        };
    try (var files =
        compiler.getStandardFileManager(
            diagnostics, Locale.ROOT, java.nio.charset.StandardCharsets.UTF_8)) {
      var compiled =
          compiler
              .getTask(
                  new StringWriter(),
                  files,
                  diagnostics,
                  List.of(
                      "--release",
                      "21",
                      "-proc:none",
                      "-Xlint:all",
                      "-Werror",
                      "-classpath",
                      classpath,
                      "-d",
                      output.toString()),
                  null,
                  List.of(unit))
              .call();
      if (name.endsWith("Good"))
        assertTrue(compiled, () -> diagnostics.getDiagnostics().toString());
      if (!compiled)
        assertTrue(
            diagnostics.getDiagnostics().stream()
                .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR));
      return compiled;
    }
  }

  private static String location(Class<?> type) throws Exception {
    return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
  }
}
