package stillwater;

import static stillwater.Inference.*;

import java.util.*;

/** Reconstruct the initial no-placement-failure trace independently of the lattice order. */
final class Packs {
  static final class Stream {
    long s;

    Stream(long d) {
      s = d ^ A;
    }

    int draw(int n) {
      int bits, value;
      do {
        s = step(s);
        bits = (int) (s >>> 17);
        value = Tables.bounded(s, n);
      } while ((n & (n - 1)) != 0 && bits - value + n - 1 < 0);
      return value;
    }

    int delta() {
      return draw(5) - draw(5);
    }
  }

  record Match(int x, int z, int index, String species, int matched, int total, String details) {}

  static List<Match> describe(long seed, List<Animal> observations) {
    Map<Group, List<Animal>> byChunk = new LinkedHashMap<>();
    for (Animal a : observations) {
      Group key =
          new Group("", (int) Math.floor(a.x()) & ~15, (int) Math.floor(a.z()) & ~15, a.biome());
      if (key.profile() != null) byChunk.computeIfAbsent(key, k -> new ArrayList<>()).add(a);
    }
    var results = new ArrayList<Match>();
    for (var item : byChunk.entrySet()) {
      Group g = item.getKey();
      var profile = g.profile();
      Stream rng = new Stream(population(seed, g));
      List<Animal> pool = new ArrayList<>(item.getValue());
      for (int pack = 1; pack <= 8 && !pool.isEmpty(); pack++) {
        rng.s = step(rng.s);
        if ((rng.s >>> 24) * 0x1p-24f >= profile.probability()) break;
        rng.draw(profile.weight());
        var e = profile.draw(rng.s);
        int count = e.min() + (e.min() == e.max() ? 0 : rng.draw(e.max() - e.min() + 1));
        int x = rng.draw(16), z = rng.draw(16), ox = x, oz = z;
        List<String> matches = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
          int yaw = packed(rng.s = step(rng.s));
          for (var it = pool.iterator(); it.hasNext(); ) {
            Animal a = it.next();
            if (a.type().equals(e.type())
                && a.yaw() == yaw
                && (mask(a.x(), a.width()) & (1 << x)) != 0
                && (mask(a.z(), a.width()) & (1 << z)) != 0) {
              matches.add("#" + i + "  X " + (g.x() + x) + "  Z " + (g.z() + z) + "  yaw " + yaw);
              it.remove();
              break;
            }
          }
          x += rng.delta();
          z += rng.delta();
          while ((x | z) >>> 4 != 0) {
            x = ox + rng.delta();
            z = oz + rng.delta();
          }
        }
        if (!matches.isEmpty())
          results.add(
              new Match(
                  g.x() >> 4,
                  g.z() >> 4,
                  pack,
                  e.type(),
                  matches.size(),
                  count,
                  "Predicted spawn positions before width adjustment\n"
                      + String.join("\n", matches)));
      }
    }
    return results;
  }
}
