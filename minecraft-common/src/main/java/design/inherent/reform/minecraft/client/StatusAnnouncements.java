package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.presentation.ui.UiDisclosure;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

/** One bounded latest offer per current text region, driven only by the existing host turn. */
final class StatusAnnouncements {
  static final long SETTLE_MILLIS = 250, INTERVAL_MILLIS = 1000;

  /** Internal admission envelope; public reading snapshots remain immutable text. */
  record Offer(UiReadingContent.Entry entry, UiDisclosure disclosure) {
    Offer {
      Objects.requireNonNull(entry);
      Objects.requireNonNull(disclosure);
    }
  }

  private record Pending(Offer offer, long since) {}

  /** A polled offer is not a native request; denial/withdrawal cannot consume the delivery slot. */
  final class Delivery {
    private final Offer offer;
    private final long now;

    private Delivery(Offer offer, long now) {
      this.offer = offer;
      this.now = now;
    }

    boolean deliver(Consumer<Component> request) {
      Objects.requireNonNull(request);
      if (active != this) return false;
      active = null;
      if (!offer.disclosure().allowed()) return false;
      var message = new UiReadingContent(List.of(offer.entry())).narrationMessage();
      // Formatting cannot poll a source. Recheck the exact captured admission at native handoff.
      if (!offer.disclosure().allowed()) return false;
      requestedOffers.put(offer.entry().id(), offer);
      lastRequest = now;
      requested = true;
      // A native exception may follow an accepted request; never automatically repeat it.
      request.accept(message);
      return true;
    }
  }

  private final int maximum;
  private final LinkedHashMap<String, Pending> pending = new LinkedHashMap<>();
  private final java.util.Map<String, Offer> requestedOffers = new java.util.HashMap<>();
  private Delivery active;
  private long lastRequest;
  private boolean requested;

  StatusAnnouncements(int maximum) {
    if (maximum < 1) throw new IllegalArgumentException("Announcement regions must be bounded");
    this.maximum = maximum;
  }

  void observe(List<Offer> offers, long now) {
    var live = new java.util.HashSet<String>();
    for (var offer : offers) {
      var entry = offer.entry();
      if (!offer.disclosure().allowed() || !entry.available() || entry.announcement().isEmpty())
        continue;
      if (!live.add(entry.id())) throw new IllegalArgumentException("Duplicate live status region");
      if (live.size() > maximum)
        throw new IllegalArgumentException("Announcement region allowance exceeded");
    }
    // Validate the complete offer before changing even one retained status interest.
    active = null;
    for (var offer : offers) {
      var entry = offer.entry();
      if (!offer.disclosure().allowed() || !entry.available() || entry.announcement().isEmpty())
        continue;
      var stamp = entry.announcement().orElseThrow();
      var requestedOffer = requestedOffers.get(entry.id());
      if (requestedOffer != null && !requestedOffer.disclosure().allowed()) {
        requestedOffers.remove(entry.id());
        requestedOffer = null;
      }
      var previous =
          requestedOffer == null ? null : requestedOffer.entry().announcement().orElseThrow();
      if (previous != null
          && previous.identity().equals(stamp.identity())
          && (stamp.revision() < previous.revision() || previous.state().equals(stamp.state()))) {
        if (stamp.revision() >= previous.revision()) requestedOffers.put(entry.id(), offer);
        pending.remove(entry.id());
        continue;
      }
      var old = pending.get(entry.id());
      if (old != null && !old.offer().disclosure().allowed()) {
        pending.remove(entry.id());
        old = null;
      }
      if (old != null
          && old.offer().entry().announcement().orElseThrow().identity().equals(stamp.identity())
          && old.offer().entry().announcement().orElseThrow().revision() > stamp.revision())
        continue;
      pending.put(
          entry.id(),
          new Pending(
              offer,
              old != null && old.offer().entry().announcement().equals(entry.announcement())
                  ? old.since()
                  : now));
    }
    pending.keySet().retainAll(live);
    requestedOffers.keySet().retainAll(live);
  }

  Optional<Delivery> poll(long now, boolean editing) {
    if (active != null || editing || requested && now - lastRequest < INTERVAL_MILLIS)
      return Optional.empty();
    for (var iterator = pending.entrySet().iterator(); iterator.hasNext(); ) {
      var entry = iterator.next();
      var value = entry.getValue().offer();
      if (!value.disclosure().allowed()) {
        iterator.remove();
        continue;
      }
      if (now - entry.getValue().since() < SETTLE_MILLIS) continue;
      iterator.remove();
      active = new Delivery(value, now);
      return Optional.of(active);
    }
    return Optional.empty();
  }

  void clear() {
    active = null;
    pending.clear();
    requestedOffers.clear();
    requested = false;
  }
}
