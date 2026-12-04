package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class EntryFactIconsTest {
  private static final Map<ClientEntryFacts.Icon, String> IDS =
      Map.ofEntries(
          Map.entry(ClientEntryFacts.Icon.CLIENT, "client"),
          Map.entry(ClientEntryFacts.Icon.SERVER, "server"),
          Map.entry(ClientEntryFacts.Icon.CLIENT_AND_SERVER, "client-and-server"),
          Map.entry(ClientEntryFacts.Icon.DEDICATED_SERVER, "dedicated-server"),
          Map.entry(ClientEntryFacts.Icon.IMMEDIATE, "immediate"),
          Map.entry(ClientEntryFacts.Icon.RELOAD, "reload"),
          Map.entry(ClientEntryFacts.Icon.REOPEN, "reopen"),
          Map.entry(ClientEntryFacts.Icon.JOIN, "next-join"),
          Map.entry(ClientEntryFacts.Icon.RESTART, "restart"),
          Map.entry(ClientEntryFacts.Icon.NEW_WORLDS, "new-worlds"),
          Map.entry(ClientEntryFacts.Icon.UNKNOWN, "unknown"));

  @Test
  void nativeStrokesAndEveryPngReproduceTheReviewedCatalogExactly() throws Exception {
    var seen = new EnumMap<ClientEntryFacts.Icon, List<String>>(ClientEntryFacts.Icon.class);
    int count = 0;
    try (var reader =
        new InputStreamReader(
            getClass().getResourceAsStream("/assets/reform/icons/catalog.json"),
            StandardCharsets.UTF_8)) {
      var catalog = JsonParser.parseReader(reader).getAsJsonObject();
      assertEquals(1, catalog.get("format").getAsInt());
      for (var element : catalog.getAsJsonArray("icons")) {
        var icon = element.getAsJsonObject();
        String id = icon.get("id").getAsString();
        int size = icon.get("size").getAsInt();
        assertTrue(size == 8 || size == 12);
        var rows = icon.getAsJsonArray("rows").asList().stream().map(v -> v.getAsString()).toList();
        assertEquals(size, rows.size());
        try (var stream =
            getClass().getResourceAsStream("/assets/reform/textures/gui/icons/" + id + ".png")) {
          var image = ImageIO.read(stream);
          assertEquals(size, image.getWidth(), id);
          assertEquals(size, image.getHeight(), id);
          for (int y = 0; y < size; y++) {
            assertTrue(rows.get(y).matches("[01]{" + size + "}"));
            for (int x = 0; x < size; x++)
              assertEquals(
                  rows.get(y).charAt(x) == '1' ? 0xffffffff : 0x00ffffff,
                  image.getRGB(x, y),
                  id + " at " + x + "," + y);
          }
        }
        for (var entry : IDS.entrySet()) {
          if (!entry.getValue().equals(id)) continue;
          assertEquals(8, size);
          char[][] actual = new char[8][8];
          for (var row : actual) Arrays.fill(row, '0');
          for (var stroke : EntryFactIcons.strokes(entry.getKey())) {
            assertTrue(stroke.x() >= 0 && stroke.y() >= 0 && stroke.y() < 8);
            assertTrue(stroke.width() > 0 && stroke.x() + stroke.width() <= 8);
            for (int x = stroke.x(); x < stroke.x() + stroke.width(); x++) {
              assertEquals('0', actual[stroke.y()][x], "Overlapping native strokes");
              actual[stroke.y()][x] = '1';
            }
          }
          assertEquals(rows, Arrays.stream(actual).map(String::new).toList(), id);
          seen.put(entry.getKey(), rows);
        }
        count++;
      }
    }
    assertEquals(21, count);
    assertEquals(11, seen.size());
    assertEquals(List.of(), EntryFactIcons.strokes(ClientEntryFacts.Icon.NONE));
    assertNotEquals(
        seen.get(ClientEntryFacts.Icon.RELOAD), seen.get(ClientEntryFacts.Icon.RESTART));
    assertNotEquals(seen.get(ClientEntryFacts.Icon.REOPEN), seen.get(ClientEntryFacts.Icon.JOIN));
  }
}
