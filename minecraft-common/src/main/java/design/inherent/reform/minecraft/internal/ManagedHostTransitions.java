package design.inherent.reform.minecraft.internal;

import design.inherent.reform.minecraft.client.NativeScreens;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Internal observation of actual native entry/return, including nested and throwing transitions.
 */
public final class ManagedHostTransitions {
  public interface Target {
    void requireNativeEntry(Screen before);
  }

  public interface Observer {
    void transitioned(Screen before, Screen actual, long entry);
  }

  private record Entry(Screen before, Entry parent, long sequence) {}

  private static final Map<Screen, Observer> hosts = new IdentityHashMap<>();
  private static Entry entered;
  private static long sequence;

  public static AutoCloseable register(Screen screen, Observer observer) {
    ClientSettingsRuntime.requireClientThread();
    if (hosts.size() >= 128) throw new IllegalStateException("Managed screen admission is full");
    if (hosts.putIfAbsent(Objects.requireNonNull(screen), Objects.requireNonNull(observer)) != null)
      throw new IllegalArgumentException("This native screen already has a managed lifetime");
    return () -> {
      ClientSettingsRuntime.requireClientThread();
      hosts.remove(screen, observer);
    };
  }

  public static long currentSequence() {
    return entered == null ? 0 : entered.sequence();
  }

  public static Screen currentBefore() {
    return entered == null ? null : entered.before();
  }

  public static void around(Screen requested, Runnable original) {
    if (hosts.isEmpty() && !(requested instanceof Target)) {
      original.run();
      return;
    }
    ClientSettingsRuntime.requireClientThread();
    var before = NativeScreens.current(Minecraft.getInstance());
    if (requested instanceof Target target) target.requireNativeEntry(before);
    int depth = 0;
    for (var at = entered; at != null; at = at.parent())
      if (++depth >= 32)
        throw new IllegalStateException("Native screen transition nesting exceeds its bound");
    var entry = new Entry(before, entered, Math.incrementExact(sequence));
    sequence = entry.sequence();
    entered = entry;
    Throwable primary = null;
    try {
      original.run();
    } catch (RuntimeException | Error failed) {
      primary = failed;
      throw failed;
    } finally {
      entered = entry.parent();
      var actual = NativeScreens.current(Minecraft.getInstance());
      Throwable cleanup = null;
      for (var item : new IdentityHashMap<>(hosts).entrySet()) {
        try {
          if (hosts.get(item.getKey()) == item.getValue())
            item.getValue().transitioned(before, actual, entry.sequence());
        } catch (RuntimeException | Error failed) {
          if (cleanup == null) cleanup = failed;
          else if (cleanup != failed) cleanup.addSuppressed(failed);
        }
      }
      if (cleanup != null) {
        if (primary != null) {
          if (primary != cleanup) primary.addSuppressed(cleanup);
        } else if (cleanup instanceof RuntimeException failed) throw failed;
        else if (cleanup instanceof Error failed) throw failed;
      }
    }
  }

  private ManagedHostTransitions() {}
}
