package stillwater;

import static stillwater.Inference.*;

import java.nio.file.*;
import java.util.*;

public class Edge {
  static void require(boolean v) {
    if (!v) throw new AssertionError();
  }

  static void replay(String file, String biome, int x, int z, boolean mixed, boolean noise)
      throws Exception {
    var a = new ArrayList<Animal>();
    var f = new ArrayList<Cell>();
    for (String line : Files.readAllLines(Path.of("src/test/data/" + file + ".animals"))) {
      String[] t = line.split(" ");
      double u = Double.parseDouble(t[1]), v = Double.parseDouble(t[2]);
      if (((int) Math.floor(u) >> 4) != x || ((int) Math.floor(v) >> 4) != z) continue;
      if (!mixed && t[0].equals("sheep")) continue;
      a.add(
          new Animal(
              t[0], u, v, Integer.parseInt(t[3]), t[0].equals("panda") ? 1.3f : .9f, biome, 0));
    }
    if (noise) {
      a.addFirst(new Animal("pig", x * 16 + 14, z * 16 + 1, 242, .9f, biome, 0));
      a.addFirst(new Animal("pig", x * 16 + 3.26, z * 16 + 8, 177, .9f, biome, 1));
      Collections.reverse(a);
    }
    for (String line : Files.readAllLines(Path.of("src/test/data/" + file + ".floor"))) {
      String[] t = line.split(" ");
      f.add(
          new Cell(
              Integer.parseInt(t[0]),
              Integer.parseInt(t[1]),
              Integer.parseInt(t[2]),
              t[3].equals("1")));
    }
    var r = solve(a, f, System.out::println);
    System.out.println(r);
    require(r != null && r.seed() == Long.parseLong(file));
    var trace = Packs.describe(r.seed(), a);
    System.out.println(trace);
    require(!trace.isEmpty());
    if (noise) require(trace.getFirst().species().equals("pig") && trace.getFirst().matched() == 4);
    if (mixed && !noise) require(trace.size() == 2);
  }

  public static void main(String[] args) throws Exception {
    History h = new History();
    h.receive(-1, 4, 0);
    require(h.get(-1, 4).label().equals("first delivery"));
    h.receive(-1, 4, 2);
    require(h.get(-1, 4).label().equals("resent"));
    h.forget(-1, 4);
    h.receive(-1, 4, 20);
    require(h.get(-1, 4).label().equals("reloaded"));
    require(mask(-14.6, 1.4f) == 3 && mask(-1.4, 1.4f) == 32768 && mask(3.21, .9f) == 0);
    var types = new TreeSet<String>();
    int rows = 0;
    for (var kv : Tables.profiles.entrySet()) {
      var p = kv.getValue();
      int lower = 0;
      for (var e : p.entries()) {
        types.add(e.type());
        rows++;
        int wanted = lower;
        lower += e.weight();
        long gate = 0;
        boolean ok = false;
        for (int i = 1; i < 200000; i++) {
          gate = step(gate);
          if ((gate >>> 24) * 0x1p-24f >= p.probability()) continue;
          int n = (int) (step(gate) >>> 17);
          int index =
              Integer.bitCount(p.weight()) == 1
                  ? (int) ((long) n * p.weight() >> 31)
                  : n % p.weight();
          if (index < wanted || index >= lower) continue;
          int variable = e.min() == e.max() ? 0 : 1;
          Group g = new Group(e.type(), 0, 0, kv.getKey());
          require(
              g.gate(gate, variable, 1, false)
                  && !g.gate(gate, 1 - variable, 1, false)
                  && !g.gate(gate, variable, e.max() + 1, false));
          ok = true;
          break;
        }
        require(ok);
      }
    }
    System.out.println(
        "Gate checks passed "
            + rows
            + " entries, "
            + types.size()
            + " species. History and clamp tests passed.");
    replay("8123210195", "bamboo_jungle", 2, 2, true, false);
    replay("-6823499005553", "forest", 1, -2, true, true);
    replay("8123210195", "bamboo_jungle", 2, 2, false, false);
  }
}
