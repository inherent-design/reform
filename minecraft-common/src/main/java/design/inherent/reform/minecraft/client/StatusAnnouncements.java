package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.presentation.ui.UiStatusStamp;
import java.util.LinkedHashMap;
import java.util.Optional;

/** One bounded latest offer per current text region, driven only by the existing host turn. */
final class StatusAnnouncements {
  static final long SETTLE_MILLIS = 250, INTERVAL_MILLIS = 1000;

  private record Pending(UiReadingContent.Entry entry, long since) {}

  private final int maximum;
  private final LinkedHashMap<String, Pending> pending = new LinkedHashMap<>();
  private final java.util.Map<String, UiStatusStamp> requestedStamps = new java.util.HashMap<>();
  private long lastRequest;
  private boolean requested;

  StatusAnnouncements(int maximum) {
    if (maximum < 1) throw new IllegalArgumentException("Announcement regions must be bounded");
    this.maximum = maximum;
  }

  void observe(UiReadingContent reading, long now) {
    var live = new java.util.HashSet<String>();
    for (var entry : reading.entries()) {
      if (!entry.available() || entry.announcement().isEmpty()) continue;
      if (!live.add(entry.id())) throw new IllegalArgumentException("Duplicate live status region");
      if (live.size() > maximum)
        throw new IllegalArgumentException("Announcement region allowance exceeded");
    }
    // Validate the complete offer before changing even one retained status interest.
    for (var entry : reading.entries()) {
      if (!entry.available() || entry.announcement().isEmpty()) continue;
      var stamp = entry.announcement().orElseThrow();
      var previous = requestedStamps.get(entry.id());
      if (previous != null
          && previous.identity().equals(stamp.identity())
          && (stamp.revision() < previous.revision() || previous.state().equals(stamp.state()))) {
        if (stamp.revision() >= previous.revision()) requestedStamps.put(entry.id(), stamp);
        pending.remove(entry.id());
        continue;
      }
      var old = pending.get(entry.id());
      if (old != null
          && old.entry().announcement().orElseThrow().identity().equals(stamp.identity())
          && old.entry().announcement().orElseThrow().revision() > stamp.revision()) continue;
      pending.put(
          entry.id(),
          new Pending(
              entry,
              old != null && old.entry().announcement().equals(entry.announcement())
                  ? old.since()
                  : now));
    }
    pending.keySet().retainAll(live);
    requestedStamps.keySet().retainAll(live);
  }

  Optional<UiReadingContent.Entry> poll(long now, boolean editing) {
    if (editing || requested && now - lastRequest < INTERVAL_MILLIS) return Optional.empty();
    for (var iterator = pending.entrySet().iterator(); iterator.hasNext(); ) {
      var entry = iterator.next();
      if (now - entry.getValue().since() < SETTLE_MILLIS) continue;
      var value = entry.getValue().entry();
      iterator.remove();
      requestedStamps.put(entry.getKey(), value.announcement().orElseThrow());
      lastRequest = now;
      requested = true;
      return Optional.of(value);
    }
    return Optional.empty();
  }

  void clear() {
    pending.clear();
    requestedStamps.clear();
    requested = false;
  }
}
