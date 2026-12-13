package stillwater;

import static stillwater.Inference.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Reproduce the bamboo jungle calculation in math.md with the released solver. */
public class Trace {
  public static void main(String[] args) throws Exception {
    var pandas = new Group("panda", 32, 32, "bamboo_jungle");
    var sheep = new Group("sheep", 32, 32, "bamboo_jungle");
    var first = new ArrayList<Point>();
    var second = new ArrayList<Point>();
    var cells = new ArrayList<Cell>();
    String base = "src/test/data/8123210195";
    for (String line : Files.readAllLines(Path.of(base + ".animals"))) {
      String[] f = line.split(" ");
      if (!f[0].equals("panda") && !f[0].equals("sheep")) continue;
      int x = (int) Double.parseDouble(f[1]) - 32, z = (int) Double.parseDouble(f[2]) - 32;
      (f[0].equals("panda") ? first : second)
          .add(new Point(x, z, Integer.parseInt(f[3]), 1 << x, 1 << z));
    }
    for (String line : Files.readAllLines(Path.of(base + ".floor"))) {
      String[] f = line.split(" ");
      cells.add(
          new Cell(
              Integer.parseInt(f[0]),
              Integer.parseInt(f[1]),
              Integer.parseInt(f[2]),
              f[3].equals("1")));
    }
    var ds = new TreeSet<Long>();
    order(pandas, first.toArray(Point[]::new), 0, new int[1], 0, ds);
    System.out.println("Pair decoration values " + ds.size());
    var low = new TreeSet<Long>();
    for (Point other : second)
      for (int j = 0; j < 2; j++)
        for (int gap : new int[] {-9, -10}) {
          lattice(
              pandas,
              new Point[] {first.get(j), first.get(1 - j), other},
              new int[] {0, gap},
              low,
              sheep);
        }
    System.out.println("Lower words " + low);
    var validator = new Validator(cells.toArray(Cell[]::new), "example");
    Result result = validator.test(low, false);
    if (result == null) result = validator.test(low, true);
    if (result == null) throw new AssertionError("No matching seed");
    long w = result.seed();
    System.out.println(result);
    var key = new FloorKey();
    for (long candidate : low) {
      System.out.println(candidate + " maps to " + population(candidate, pandas));
      key.init(candidate);
      for (Cell c : cells)
        if (key.predict(c) != c.bed()) {
          System.out.println("First mismatch in file order for " + candidate + " at " + c);
          break;
        }
    }
    int[] survivors = new int[33];
    int fullMatches = 0;
    int longestFalsePrefix = 0;
    for (long candidate : low)
      for (long high = 0; high < 65536; high++) {
        key.init((high << 48) | candidate);
        int passed = 0;
        for (Cell cell : cells) {
          if (key.predict(cell) != cell.bed()) break;
          passed++;
        }
        for (int k = 0; k <= Math.min(passed, 32); k++) survivors[k]++;
        if (passed == cells.size()) fullMatches++;
        else longestFalsePrefix = Math.max(longestFalsePrefix, passed);
      }
    System.out.println("Survivors after 0 through 32 blocks " + Arrays.toString(survivors));
    System.out.println("Full matches " + fullMatches);
    System.out.println("First unique prefix " + (longestFalsePrefix + 1));
    if (fullMatches != 1) throw new AssertionError();
    long a = step(w ^ A), b = step(a), c = step(b), d = step(c);
    System.out.println("Odd multipliers " + scale(a, b) + " " + scale(c, d));
    long decoration = population(w, pandas), s = decoration ^ A;
    System.out.println("Decoration " + decoration + " state 0 " + s);
    for (int i = 1; i <= 20; i++) {
      s = step(s);
      System.out.printf(
          "%2d %15d gate=%.7f weight=%3d count=%d pos=%2d yaw=%3d mod5=%d%n",
          i,
          s,
          (s >>> 24) * 0x1p-24,
          Tables.bounded(s, 170),
          1 + Tables.bounded(s, 2),
          s >>> 44,
          packed(s),
          Tables.bounded(s, 5));
    }
    key.init(w);
    System.out.printf("Floor key %016x %016x%n", key.a, key.b);
    for (Cell cell : cells.subList(0, 4))
      System.out.printf(
          "%s hash=%016x top=%d%n", cell, cell.hash(), output(key.a ^ cell.hash(), key.b) >>> 40);
    int[] counts = new int[3];
    for (int head : heads) {
      int size = 0;
      for (int i = head; i >= 0; i = next[i]) size++;
      counts[size]++;
    }
    System.out.println("Lookup histogram " + Arrays.toString(counts));
    int exceptions = 0;
    for (long t = 0; t < (1L << 24); t++) if (packed(t << 24) != (t >>> 16)) exceptions++;
    System.out.println("Yaw bin exceptions " + exceptions);
    if (w != 8123210195L || ds.size() != 3733 || low.size() != 2 || result.checked() != 9216)
      throw new AssertionError();
  }
}
