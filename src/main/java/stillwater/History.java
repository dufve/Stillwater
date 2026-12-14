package stillwater;

import java.util.*;

final class History {
  static final class Stamp {
    final int first;
    int last, deliveries, reloads;
    boolean loaded;
    Palettes pattern = Palettes.UNKNOWN;

    Stamp(int tick) {
      first = tick;
    }

    String label() {
      return reloads > 0 ? "reloaded" : deliveries > 1 ? "resent" : "first delivery";
    }
  }

  final LinkedHashMap<Long, Stamp> chunks = new LinkedHashMap<>();

  static long key(int x, int z) {
    return ((long) x << 32) ^ (z & 0xffffffffL);
  }

  Stamp get(int x, int z) {
    return chunks.get(key(x, z));
  }

  void receive(int x, int z, int tick) {
    receive(x, z, tick, Palettes.UNKNOWN);
  }

  void receive(int x, int z, int tick, Palettes pattern) {
    Stamp c = chunks.computeIfAbsent(key(x, z), k -> new Stamp(tick));
    if (c.deliveries > 0 && !c.loaded) c.reloads++;
    c.pattern = pattern;
    c.last = tick;
    c.deliveries++;
    c.loaded = true;
    if (chunks.size() > 32768) chunks.pollFirstEntry();
  }

  void forget(int x, int z) {
    var c = get(x, z);
    if (c != null) c.loaded = false;
  }
}
