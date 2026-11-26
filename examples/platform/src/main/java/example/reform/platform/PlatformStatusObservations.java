package example.reform.platform;

import com.google.gson.JsonArray;
import net.minecraft.network.chat.Component;

/** Passive native non-interrupting system-request entries, before option/audio gating. */
public final class PlatformStatusObservations {
  private static boolean active;
  private static final java.util.List<String> requests = new java.util.ArrayList<>();

  private PlatformStatusObservations() {}

  static void begin() {
    requests.clear();
    active = true;
  }

  static void end() {
    active = false;
  }

  public static void requested(Component message) {
    if (!active || !message.getString().startsWith("Recovery status:")) return;
    if (requests.size() >= 64)
      throw new AssertionError("Status request observation allowance exceeded");
    requests.add(message.getString());
  }

  static int size() {
    return requests.size();
  }

  static boolean since(int offset, String message) {
    return requests.subList(offset, requests.size()).contains(message);
  }

  static JsonArray report() {
    var array = new JsonArray();
    requests.forEach(array::add);
    return array;
  }
}
