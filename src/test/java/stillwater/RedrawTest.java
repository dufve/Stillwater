package stillwater;

import static stillwater.Inference.*;

import java.math.BigInteger;
import java.util.*;

/** Generate the observations with java.util.Random, independently of the inverse solver. */
public class RedrawTest {
  private static Point point(int x, int z, Random r) {
    return new Point(x, z, (int) (r.nextFloat() * 256), 1 << x, 1 << z);
  }

  private static void checkDual(Lattice search) {
    for (int i = 0; i < search.n; i++)
      for (int j = 0; j < search.n; j++) {
        BigInteger dot = BigInteger.ZERO;
        for (int k = 0; k < search.n; k++)
          dot =
              dot.add(
                  BigInteger.valueOf(search.b[i][k])
                      .multiply(BigInteger.valueOf(search.dual[j][k])));
        if (!dot.equals(BigInteger.valueOf(i == j ? 1L << 52 : 0)))
          throw new AssertionError("Inverse basis mismatch");
      }
  }

  public static void main(String[] args) {
    var pandas = new Group("panda", 0, 0, "bamboo_jungle");
    var seen = new HashSet<Integer>();
    var seeds = new Random(26);
    for (int i = 0; i < 2000000 && seen.size() < 16; i++) {
      long w = seeds.nextLong() & M;
      var r = new Random(w);
      if (r.nextFloat() >= .1f || r.nextInt(170) < 90 || r.nextInt(2) != 1) continue;
      int ox = r.nextInt(16), oz = r.nextInt(16), x = ox, z = oz;
      var pts = new Point[3];
      var counts = new int[2];
      for (int j = 0; j < 2; j++) {
        pts[j] = point(x, z, r);
        int draws = 0;
        do {
          if (draws++ > 0) {
            x = ox;
            z = oz;
          }
          x += r.nextInt(5) - r.nextInt(5);
          z += r.nextInt(5) - r.nextInt(5);
        } while (x < 0 || x >= 16 || z < 0 || z >= 16);
        counts[j] = draws - 1;
      }
      if (counts[0] > 1 || counts[1] > 3 || r.nextFloat() >= .1f) continue;
      int row = r.nextInt(170);
      if (row >= 90) continue;
      String type =
          row < 12
              ? "sheep"
              : row < 22
                  ? "pig"
                  : row < 32 ? "chicken" : row < 40 ? "cow" : row < 50 ? "chicken" : "parrot";
      int variable = row >= 50 ? 1 : 0;
      if (variable == 1) r.nextInt(2);
      int gap = 9 + variable + 4 * counts[1];
      if (!seen.add(counts[0] * 100 + gap)) continue;
      pts[2] = point(r.nextInt(16), r.nextInt(16), r);
      var other = new Group(type, 0, 0, "bamboo_jungle");
      var low = new HashSet<Long>();
      var search =
          new Lattice(pandas, pts, new int[] {counts[0], -groupGap(counts[1], variable)}, low);
      search.secondGroup = other;
      search.run();
      checkDual(search);
      if (!low.contains(w)) throw new AssertionError("Missing state for gap " + gap);
      low.clear();
      lattice(
          pandas, pts, new int[] {counts[0], -(counts[1] == 0 ? gap + 4 : gap - 4)}, low, other);
      if (low.contains(w)) throw new AssertionError("Wrong boundary accepted");
    }
    if (seen.size() != 16) throw new AssertionError(seen);
    for (int n : new int[] {2, 5, 16, 170}) {
      long first = (1L << 31) - (1L << 31) % n;
      if (Tables.rejected((first - 1) << 17, n)
          || first < (1L << 31) && !Tables.rejected(first << 17, n))
        throw new AssertionError("Rejection limit");
    }
    System.out.println("All 16 mixed schedules passed.");
  }
}
