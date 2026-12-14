package stillwater;

import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Session observations only. No Minecraft API or world seed input. */
public final class Inference {
  public record Animal(
      String type, double x, double z, int yaw, float width, String biome, int penalty) {
    public Animal(String type, double x, double z, int yaw) {
      this(type, x, z, yaw, 0, "", 0);
    }
  }

  public record Cell(int x, int y, int z, boolean bed) {
    long hash() {
      long a = x * 3129871 ^ z * 116129781L ^ y;
      return (a * a * 42317861L + 11 * a) >> 16;
    }
  }

  public record Result(long seed, String group, int lowCount, String method, int checked) {}

  record Group(String type, int x, int z, String biome) {
    Tables.Profile profile() {
      return Tables.profiles.get(biome);
    }

    boolean gate(long state, int variable, int count, boolean exact) {
      Tables.Profile profile = profile();
      if (profile == null) return (state >>> 24) < 1677722;
      if ((state >>> 24) * 0x1p-24f >= profile.probability()) return false;
      long species = step(state);
      if (Tables.rejected(species, profile.weight())) return false;
      var entry = profile.draw(species);
      if (variable != 0 && Tables.rejected(step(species), entry.max() - entry.min() + 1))
        return false;
      if (!entry.type().equals(type) || (entry.min() != entry.max()) != (variable == 1))
        return false;
      int n =
          entry.min()
              + (variable == 0
                  ? 0
                  : Tables.bounded(step(step(state)), entry.max() - entry.min() + 1));
      return exact ? n == count : n >= count;
    }

    public String toString() {
      return type
          + " in chunk "
          + (x >> 4)
          + ", "
          + (z >> 4)
          + (biome.isEmpty() ? "" : " (" + biome.replace('_', ' ') + ")");
    }
  }

  record Point(int x, int z, int yaw, int xm, int zm) {
    boolean matches(int a, int b) {
      return (xm & (1 << a)) != 0 && (zm & (1 << b)) != 0;
    }
  }

  static int mask(double coordinate, float width) {
    int origin = ((int) Math.floor(coordinate)) & ~15;
    if (!Double.isFinite(coordinate)) return 0;
    int m = 0;
    for (int i = 0; i < 16; i++) {
      double expected =
          Math.clamp((double) origin + i, origin + (double) width, origin + 16.0 - width);
      if (Math.abs(expected - coordinate) < 1e-6) m |= 1 << i;
    }
    return m;
  }

  static int[] values(int mask) {
    int[] v = new int[Integer.bitCount(mask)];
    for (int i = 0; mask != 0; mask &= mask - 1) v[i++] = Integer.numberOfTrailingZeros(mask);
    return v;
  }

  static void lattice(Group g, Point[] p, int[] gaps, Set<Long> low) {
    lattice(g, p, gaps, low, null);
  }

  static void lattice(Group g, Point[] p, int[] gaps, Set<Long> low, Group other) {
    Point first = p[0];
    for (int x : values(first.xm))
      for (int z : values(first.zm)) {
        p[0] = new Point(x, z, first.yaw, first.xm, first.zm);
        var search = new Lattice(g, p, gaps, low);
        search.secondGroup = other;
        search.run();
      }
    p[0] = first;
  }

  static final long M = (1L << 48) - 1, A = 25214903917L;

  static long step(long s) {
    return (s * A + 11) & M;
  }

  static long back(long s) {
    return ((s - 11) * 246154705703781L) & M;
  }

  static long scale(long u, long v) {
    return (((u >>> 16) << 32) + (int) (v >>> 16)) | 1;
  }

  static long population(long w, Group g) {
    long a = step(w ^ A), b = step(a), c = step(b), d = step(c);
    return (w ^ (g.x * scale(a, b) + g.z * scale(c, d))) & M;
  }

  static int v(Group g) {
    return Math.min(16, Integer.numberOfTrailingZeros(g.x() | g.z()));
  }

  static int lag(Group g) {
    return Math.max(0, 16 - v(g) - (Integer.numberOfTrailingZeros(g.x() + g.z()) > v(g) ? 1 : 0));
  }

  static void liftFast(long d, long w, int n, int delay, Group g, Set<Long> low) {
    long diff = population(w, g) ^ d;
    if ((diff & ((1L << (n - delay)) - 1)) != 0) return;
    if (n == 48) {
      if (diff == 0) low.add(w);
      return;
    }
    liftFast(d, w, n + 1, delay, g, low);
    liftFast(d, w | (1L << n), n + 1, delay, g, low);
  }

  static void start(long d, Group g, Set<Long> low) {
    int inc = 2 << v(g);
    for (long w = (d ^ (g.x() + g.z())) & (inc - 1); w < 131072; w += inc)
      liftFast(d, w, 17, lag(g), g, low);
  }

  static boolean reachable(int a, int b) {
    // Dilate the possible starting positions by four blocks in either direction.
    int two = a | (a << 1) | (a >>> 1) | (a << 2) | (a >>> 2);
    return ((two | (two << 2) | (two >>> 2)) & b) != 0;
  }

  static int cost(Group g, List<Point> p) {
    int dx = Math.abs(p.get(0).x() - p.get(1).x()), dz = Math.abs(p.get(0).z() - p.get(1).z());
    if (dx > 4 || dz > 4) {
      if (p.stream().allMatch(q -> Integer.bitCount(q.xm) + Integer.bitCount(q.zm) == 2))
        return Integer.MAX_VALUE;
      dx = Math.min(4, dx);
      dz = Math.min(4, dz);
    }
    return (5 - dx) * (5 - dz) << lag(g);
  }

  static int packed(long s) {
    float deg = (s >>> 24) * (360f / 16777216f);
    return (int) (deg * 256f / 360f) & 255;
  }

  static void interrupt() {
    if (Thread.currentThread().isInterrupted()) throw new CancellationException();
  }

  static final int MAX_BOUNDARY_REDRAWS = 3;

  static int groupGap(int redraws, int variable) {
    return 9 + 4 * redraws + variable;
  }

  static boolean nearEdge(Point p) {
    // At least one possible local position must be within four blocks of an edge.
    return ((p.xm | p.zm) & 0xf00f) != 0;
  }

  // A scaled lattice for X, Z and 2 to 4 yaw bytes. Each coordinate has
  // width 2^44 after multiplying the yaw coordinates by 16.
  static final class Lattice {
    final int n;
    final Group group;
    Group secondGroup;
    final Point[] p;
    final int[] gaps;
    final Set<Long> low;
    final long[][] b = new long[6][6];
    // Column i of 2^52 times the inverse basis, stored as a row.
    final long[][] dual = new long[6][6];
    final long[] min = new long[6], max = new long[6];
    final long[][] lower = new long[6][6], upper = new long[6][6], partial = new long[7][6];
    final double[][] orth = new double[6][6], mu = new double[6][6];
    final double[] norm = new double[6];

    Lattice(Group g, Point[] p, int[] gaps, Set<Long> low) {
      this.group = g;
      this.p = p;
      this.gaps = gaps;
      this.low = low;
      n = p.length + 2;
    }

    void gs() {
      for (int i = 0; i < n; i++) {
        for (int t = 0; t < n; t++) orth[i][t] = b[i][t];
        for (int j = 0; j < i; j++) {
          double q = 0;
          for (int t = 0; t < n; t++) q += orth[i][t] * orth[j][t];
          mu[i][j] = q /= norm[j];
          for (int t = 0; t < n; t++) orth[i][t] -= q * orth[j][t];
        }
        norm[i] = 0;
        for (int t = 0; t < n; t++) norm[i] += orth[i][t] * orth[i][t];
      }
    }

    void reduce() {
      gs();
      for (int k = 1; k < n; ) {
        for (int j = k - 1; j >= 0; j--) {
          long q = Math.round(mu[k][j]);
          if (q != 0) {
            for (int t = 0; t < n; t++) {
              b[k][t] = Math.subtractExact(b[k][t], Math.multiplyExact(q, b[j][t]));
              dual[j][t] = Math.addExact(dual[j][t], Math.multiplyExact(q, dual[k][t]));
            }
            gs();
          }
        }
        if (norm[k] >= (.95 - mu[k][k - 1] * mu[k][k - 1]) * norm[k - 1]) k++;
        else {
          long[] v = b[k];
          b[k] = b[k - 1];
          b[k - 1] = v;
          v = dual[k];
          dual[k] = dual[k - 1];
          dual[k - 1] = v;
          gs();
          k = Math.max(1, k - 1);
        }
      }
    }

    void verify(long s) {
      long orig = s;
      int x = (int) (s >>> 44), z = (int) ((s = step(s)) >>> 44);
      if (x != p[0].x || z != p[0].z) return;
      for (int i = 0; i < p.length; i++) {
        if (i > 0) {
          int code = gaps[i - 1];
          boolean boundary = code < 0;
          int redraws = boundary ? (-code - 9) / 4 : code;
          for (int r = 0; r <= redraws; r++) {
            if (r > 0) {
              x = p[0].x;
              z = p[0].z;
            }
            long a = step(s), b = step(a), c = step(b);
            s = step(c);
            if (Tables.rejected(a, 5)
                || Tables.rejected(b, 5)
                || Tables.rejected(c, 5)
                || Tables.rejected(s, 5)) return;
            x += Tables.bounded(a, 5) - Tables.bounded(b, 5);
            z += Tables.bounded(c, 5) - Tables.bounded(s, 5);
            if (((x | z) >>> 4 == 0) != (r == redraws)) return;
          }
          if (boundary) {
            int variable = (-code - 9) % 4;
            s = step(s);
            if (variable > 1 || secondGroup == null || !secondGroup.gate(s, variable, 1, false))
              return;
            s = step(s);
            if (variable == 1) s = step(s);
            x = (int) ((s = step(s)) >>> 44);
            z = (int) ((s = step(s)) >>> 44);
          }
        }
        s = step(s);
        if (packed(s) != p[i].yaw || !p[i].matches(x, z)) return;
      }
      long gate = back(back(orig));
      for (int variable = 0; variable <= 1; variable++, gate = back(gate)) {
        boolean mixed = gaps[gaps.length - 1] < 0;
        if (!group.gate(gate, variable, mixed ? 2 : p.length, mixed)) continue;
        long d = back(gate) ^ A;
        if (p.length == 2) low.add(d);
        else start(d, group, low);
      }
    }

    // Project the inclusive integer box onto each coefficient of the reduced basis.
    // Wide products occur only here, outside the enumeration loop.
    boolean bounds() {
      for (int i = 0; i < n; i++) {
        BigInteger lo = BigInteger.ZERO, hi = BigInteger.ZERO;
        for (int j = 0; j < n; j++) {
          BigInteger d = BigInteger.valueOf(dual[i][j]);
          BigInteger l = d.multiply(BigInteger.valueOf(lower[0][j]));
          BigInteger h = d.multiply(BigInteger.valueOf(upper[0][j]));
          lo = lo.add(l.min(h));
          hi = hi.add(l.max(h));
        }
        min[i] = lo.negate().shiftRight(52).negate().longValueExact();
        max[i] = hi.shiftRight(52).longValueExact();
        if (min[i] > max[i]) return false;
      }
      // When choosing coefficient i, allow all contributions from rows below i.
      for (int i = 1; i < n; i++)
        for (int j = 0; j < n; j++) {
          long a = Math.multiplyExact(min[i - 1], b[i - 1][j]);
          long c = Math.multiplyExact(max[i - 1], b[i - 1][j]);
          lower[i][j] = Math.subtractExact(lower[i - 1][j], Math.max(a, c));
          upper[i][j] = Math.subtractExact(upper[i - 1][j], Math.min(a, c));
        }
      return true;
    }

    void enumerate(int i) {
      long lo = min[i], hi = max[i];
      for (int j = 0; j < n; j++) {
        long v = b[i][j],
            l = Math.subtractExact(lower[i][j], partial[i + 1][j]),
            h = Math.subtractExact(upper[i][j], partial[i + 1][j]);
        if (v == 0) {
          if (l > 0 || h < 0) return;
          continue;
        }
        lo = Math.max(lo, Math.ceilDiv(v > 0 ? l : h, v));
        hi = Math.min(hi, Math.floorDiv(v > 0 ? h : l, v));
        if (lo > hi) return;
      }
      for (long q = lo; q <= hi; q++) {
        if ((q & 8191) == 0) interrupt();
        if (i == 0) verify(Math.addExact(partial[1][0], Math.multiplyExact(q, b[0][0])));
        else {
          for (int j = 0; j < n; j++)
            partial[i][j] = Math.addExact(partial[i + 1][j], Math.multiplyExact(q, b[i][j]));
          enumerate(i - 1);
        }
      }
    }

    void run() {
      interrupt();
      dual[0][0] = 1L << 52;
      long mult = 1, add = 0;
      for (int j = 0; j < n; j++) {
        int steps = j == 0 ? 0 : j < 3 ? 1 : gaps[j - 3] < 0 ? -gaps[j - 3] : 5 + 4 * gaps[j - 3];
        while (steps-- > 0) {
          mult = mult * A & M;
          add = step(add);
        }
        int f = j < 2 ? 1 : 16;
        b[0][j] = mult * f;
        if (j > 0) {
          b[j][j] = (M + 1) * f;
          dual[j][0] = -16 * mult;
          dual[j][j] = 16 / f;
        }
        int v = j == 0 ? p[0].x : j == 1 ? p[0].z : p[j - 2].yaw;
        lower[0][j] = ((long) v << 44) - add * f;
        upper[0][j] = lower[0][j] + (1L << 44) - 1;
      }
      reduce();
      if (bounds()) enumerate(n - 1);
    }
  }

  static void order(Group g, Point[] p, int i, int[] gaps, int budget, Set<Long> low) {
    if (i == p.length) {
      lattice(g, p, gaps, low);
      return;
    }
    for (int k = i; k < p.length; k++) {
      Point t = p[i];
      p[i] = p[k];
      p[k] = t;
      if (i == 0) order(g, p, 1, gaps, budget, low);
      else
        for (int r = 0; r <= budget; r++) {
          Point a = p[i - 1], from = r == 0 ? a : p[0], to = p[i];
          if (r > 0 && !nearEdge(a)) continue;
          if (!reachable(from.xm, to.xm) || !reachable(from.zm, to.zm)) continue;
          gaps[i - 1] = r;
          order(g, p, i + 1, gaps, budget - r, low);
        }
      t = p[i];
      p[i] = p[k];
      p[k] = t;
    }
  }

  static long mix(long x) {
    x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
    x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
    return x ^ (x >>> 31);
  }

  static long output(long a, long b) {
    return Long.rotateLeft(a + b, 17) + a;
  }

  static long second(long a, long b) {
    b ^= a;
    return output(Long.rotateLeft(a, 49) ^ b ^ (b << 21), Long.rotateLeft(b, 28));
  }

  static final class FloorKey {
    long seed, a, b;

    void init(long s) {
      seed = s;
      long u = s ^ 0x6a09e667f3bcc909L;
      long l = mix(u), h = mix(u + 0x9e3779b97f4a7c15L);
      // Big-endian halves of MD5("minecraft:bedrock_floor").
      long c = output(l, h) ^ 0xbbf7928b7bf1d285L, d = second(l, h) ^ 0xc4dc7cf90e1b3b94L;
      if ((c | d) == 0) {
        c = 0x9e3779b97f4a7c15L;
        d = 0x6a09e667f3bcc909L;
      }
      a = output(c, d);
      b = second(c, d);
    }

    boolean predict(Cell p) {
      long x = a ^ p.hash();
      long v = (x | b) == 0 ? output(0x9e3779b97f4a7c15L, 0x6a09e667f3bcc909L) : output(x, b);
      return (v >>> 40) * 5 < ((long) (-59 - p.y) << 24);
    }
  }

  // Low 16 bits of the first LCG state, indexed by the second output residue.
  static final int[] heads = new int[65536], next = new int[65536];

  static {
    Arrays.fill(heads, -1);
    for (int i = 0; i < 65536; i++) {
      int b = (int) (step(i) >>> 16) & 65535;
      next[i] = heads[b];
      heads[b] = i;
    }
  }

  static final class Validator {
    final Cell[] cells;
    final FloorKey key = new FloorKey();
    final String label;

    Validator(Cell[] cells, String label) {
      this.cells = cells;
      this.label = label;
    }

    Result check(long seed, int count, String method) {
      key.init(seed);
      for (Cell c : cells) if (key.predict(c) != c.bed) return null;
      return new Result(seed, label, count, method, cells.length);
    }

    Result test(Collection<Long> low, boolean full) {
      for (long w : low) {
        interrupt();
        if (!full) {
          int y = (int) w;
          long x = (w - y) >>> 32;
          for (int i = heads[(int) (y - A * x) & 65535]; i != -1; i = next[i]) {
            long second = (((long) y << 16) | (step(i) & 65535)) & M;
            Result r =
                check(((back(second) >>> 16) << 32) + y, low.size(), "Java random-seed lookup");
            if (r != null) return r;
          }
          Result r = check((w << 16) >> 16, low.size(), "signed 48-bit seed");
          if (r != null) return r;
        } else
          for (int h = 0; h < 65536; h++) {
            if ((h & 8191) == 0) interrupt();
            Result r = check(w | ((long) h << 48), low.size(), "upper 16-bit search");
            if (r != null) return r;
          }
      }
      return null;
    }
  }

  // A witness is a possible first member of a separate generation group.
  static int witness(long w, Group g, Map<Group, List<Point>> groups) {
    int best = 0;
    for (var e : groups.entrySet()) {
      Group h = e.getKey();
      if (h.x == g.x && h.z == g.z) continue;
      long s = step(population(w, h) ^ A);
      if ((s >>> 24) >= 1677722) continue;
      s = step(step(s));
      for (int j = 0; j < 2; j++, s = step(s)) {
        int x = (int) (s >>> 44), z = (int) (step(s) >>> 44);
        for (Point p : e.getValue())
          if (p.matches(x, z)) {
            if (packed(step(step(s))) == p.yaw) return 2;
            best = 1;
          }
      }
    }
    return best;
  }

  static void mixed(
      Group g, List<Point> pair, Group h, List<Point> others, boolean expanded, Set<Long> low) {
    for (int intra = 0; intra <= 1; intra++)
      for (int boundary = 0; boundary <= MAX_BOUNDARY_REDRAWS; boundary++) {
        if (expanded != (intra + boundary > 0)) continue;
        for (int j = 0; j < 2; j++) {
          Point a = pair.get(j), b = pair.get(1 - j);
          if (intra > 0 && !nearEdge(a) || boundary > 0 && !nearEdge(b)) continue;
          for (int variable = 0; variable <= 1; variable++)
            for (Point other : others)
              lattice(
                  g,
                  new Point[] {a, b, other},
                  new int[] {intra, -groupGap(boundary, variable)},
                  low,
                  h);
        }
      }
  }

  static Result pairs(Group g, Map<Group, List<Point>> groups, Cell[] cells, Consumer<String> log) {
    var ds = new LinkedHashSet<Long>();
    order(g, groups.get(g).toArray(Point[]::new), 0, new int[1], 1, ds);
    long[] d = ds.stream().mapToLong(Long::longValue).toArray();
    int workers = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
    log.accept("Pair " + g + " | " + d.length + " population words, " + workers + " workers");
    var pool =
        Executors.newFixedThreadPool(
            workers, Thread.ofPlatform().daemon().name("Stillwater pair ", 0).factory());
    var cursor = new AtomicInteger();
    var found = new AtomicReference<Result>();
    var tasks = new ArrayList<Future<?>>();
    var weak = new ConcurrentLinkedQueue<Long>();
    var rest = new ConcurrentLinkedQueue<Long>();
    try {
      for (int t = 0; t < workers; t++)
        tasks.add(
            pool.submit(
                () -> {
                  var validator =
                      new Validator(
                          cells,
                          "a pair of "
                              + g.type.replace('_', ' ')
                              + " spawns in chunk "
                              + (g.x >> 4)
                              + ", "
                              + (g.z >> 4));
                  var low = new HashSet<Long>();
                  var strong = new ArrayList<Long>();
                  while (found.get() == null) {
                    interrupt();
                    int i = cursor.getAndAdd(32);
                    if (i >= d.length) break;
                    low.clear();
                    strong.clear();
                    for (int k = i; k < Math.min(i + 32, d.length); k++) start(d[k], g, low);
                    for (long w : low) {
                      int score = witness(w, g, groups);
                      if (score == 2) strong.add(w);
                      else if (score == 1) weak.add(w);
                      else if (g.profile() != null) rest.add(w);
                    }
                    Result r = validator.test(low, false);
                    if (r == null) r = validator.test(strong, true);
                    if (r != null) found.compareAndSet(null, r);
                  }
                }));
      for (var task : tasks) task.get();
    } catch (InterruptedException ex) {
      throw new CancellationException();
    } catch (ExecutionException ex) {
      throw new IllegalStateException(ex.getCause());
    } finally {
      pool.shutdownNow();
    }
    if (found.get() != null) return found.get();
    log.accept("Position-only witnesses left " + weak.size() + " candidates");
    Result r =
        new Validator(cells, "two " + g.type + " spawns and another animal’s position")
            .test(weak, true);
    if (r != null || rest.isEmpty()) return r;
    log.accept(
        "Testing arbitrary upper bits for " + rest.size() + " biome-compatible pair candidates.");
    return new Validator(cells, "2 " + g + " (biome-filtered pair)").test(rest, true);
  }

  static void subsets(
      List<Point> pts, int n, int from, List<Point> selected, List<List<Point>> out) {
    if (out.size() >= 24) return;
    if (n == 0) {
      out.add(List.copyOf(selected));
      return;
    }
    for (int i = from; i <= pts.size() - n && out.size() < 24; i++) {
      Point p = pts.get(i);
      boolean near = selected.isEmpty();
      for (Point q : selected)
        if (Math.abs(p.x - q.x) <= 5 && Math.abs(p.z - q.z) <= 5) near = true;
      if (!near && n == 1 && selected.size() == 1) continue;
      selected.add(p);
      subsets(pts, n - 1, i + 1, selected, out);
      selected.removeLast();
    }
  }

  public static Result solve(List<Animal> mobs, List<Cell> floor, Consumer<String> log) {
    return solve(mobs, floor, log, (group, size) -> {});
  }

  static Result solve(
      List<Animal> mobs,
      List<Cell> floor,
      Consumer<String> log,
      java.util.function.BiConsumer<Group, Integer> replay) {
    if (floor.size() < 1024) return null;
    var cells = new LinkedHashSet<>(floor).toArray(Cell[]::new);
    if (cells.length < 1024) return null;
    // Put the least likely observed outcomes first for fast rejection.
    Arrays.sort(cells, Comparator.comparingInt(c -> c.bed ? -59 - c.y : c.y + 64));
    Map<Group, List<Point>> groups = new LinkedHashMap<>();
    Map<Group, List<Integer>> penalties = new HashMap<>();
    var sortedMobs = new ArrayList<>(mobs);
    sortedMobs.sort(Comparator.comparingInt(Animal::penalty));
    for (Animal a : sortedMobs) {
      int x = (int) Math.floor(a.x), z = (int) Math.floor(a.z);
      int xm = mask(a.x, a.width), zm = mask(a.z, a.width);
      if (a.width == 0) {
        // Old offline captures did not store entity dimensions.
        if (xm == 0 && (x & 15) <= 1) xm = (x & 15) == 0 ? 1 : 3;
        if (zm == 0 && (z & 15) <= 1) zm = (z & 15) == 0 ? 1 : 3;
        if (xm == 0 && (x & 15) == 14) xm = 1 << 15;
        if (zm == 0 && (z & 15) == 14) zm = 1 << 15;
      }
      if (xm == 0 || zm == 0) continue;
      var profile = Tables.profiles.get(a.biome);
      if (profile != null && !profile.contains(a.type)) continue;
      Group g = new Group(a.type, x & ~15, z & ~15, a.biome);
      penalties.computeIfAbsent(g, k -> new ArrayList<>()).add(a.penalty);
      groups
          .computeIfAbsent(g, k -> new ArrayList<>())
          .add(
              new Point(
                  Integer.numberOfTrailingZeros(xm),
                  Integer.numberOfTrailingZeros(zm),
                  a.yaw,
                  xm,
                  zm));
    }
    log.accept(
        groups.values().stream().mapToInt(List::size).sum()
            + " of "
            + mobs.size()
            + " animals fit spawn positions and available biome tables.");
    var keys = new ArrayList<>(groups.keySet());
    keys.sort(
        Comparator.comparingInt(
                (Group g) -> penalties.get(g).get(Math.min(1, groups.get(g).size() - 1)))
            .thenComparingInt(Inference::lag));
    // A second species in the chunk can expose the next generation group.
    for (boolean expanded : new boolean[] {false, true})
      for (Group g : keys)
        if (groups.get(g).size() == 2) {
          var pair = groups.get(g);
          for (Group h : keys)
            if (h.x == g.x && h.z == g.z && !g.equals(h)) {
              var low = new LinkedHashSet<Long>();
              mixed(g, pair, h, groups.get(h), expanded, low);
              if (expanded && low.isEmpty()) continue;
              log.accept(
                  (expanded ? "Consecutive groups with redraws " : "Consecutive groups ")
                      + g
                      + " + "
                      + h.type
                      + " | "
                      + low.size()
                      + " lower 48-bit candidates");
              var validator =
                  new Validator(
                      cells,
                      "two "
                          + g.type.replace('_', ' ')
                          + " spawns and one "
                          + h.type.replace('_', ' ')
                          + " spawn in chunk "
                          + (g.x >> 4)
                          + ", "
                          + (g.z >> 4));
              Result r = validator.test(low, false);
              if (r == null) r = validator.test(low, true);
              if (r != null) return r;
            }
        }
    for (int budget = 0; budget <= 1; budget++)
      for (int size : new int[] {4, 3}) {
        keys.sort(
            Comparator.comparingInt(
                    (Group g) ->
                        penalties.get(g).size() < size
                            ? Integer.MAX_VALUE
                            : penalties.get(g).get(size - 1))
                .thenComparingInt(Inference::lag));
        for (Group g : keys) {
          var pts = groups.get(g);
          if (pts.size() < size) continue;
          var subsets = new ArrayList<List<Point>>();
          subsets(pts, size, 0, new ArrayList<>(), subsets);
          for (var sub : subsets) {
            interrupt();
            var low = new LinkedHashSet<Long>();
            order(g, sub.subList(0, size).toArray(Point[]::new), 0, new int[size - 1], budget, low);
            if (low.isEmpty()) continue;
            replay.accept(g, size);
            log.accept(
                g + " · " + size + " animals, " + low.size() + " possible lower 48-bit values");
            var v =
                new Validator(
                    cells,
                    "a "
                        + g.type.replace('_', ' ')
                        + " group of "
                        + size
                        + " in chunk "
                        + (g.x >> 4)
                        + ", "
                        + (g.z >> 4));
            Result r = v.test(low, false);
            if (r != null) return r;
            var sorted = new ArrayList<>(low);
            sorted.sort(Comparator.comparingInt(w -> -witness(w, g, groups)));
            r = v.test(sorted, true);
            if (r != null) return r;
          }
        }
      }
    keys.removeIf(g -> groups.get(g).size() != 2 || cost(g, groups.get(g)) == Integer.MAX_VALUE);
    keys.sort(
        Comparator.comparingLong(
            g -> (long) cost(g, groups.get(g)) * (1L + penalties.get(g).get(1))));
    for (Group g : keys) {
      interrupt();
      Result r = pairs(g, groups, cells, log);
      if (r != null) return r;
    }
    return null;
  }
}
