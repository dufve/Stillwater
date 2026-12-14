package stillwater;

import static stillwater.Inference.*;

import java.util.*;

public class YawControl {
  public static void main(String[] args) {
    var g = new Group("pig", 0, 0, "forest");
    var rng = new Random(715);
    int[] xs = {2, 1, 2, 2}, zs = {9, 8, 9, 13}, yaw = {245, 30, 54, 125};
    int hits = 0;
    for (int k = 0; k <= 1000; k++) {
      Point[] p = new Point[4];
      for (int i = 0; i < 4; i++)
        p[i] = new Point(xs[i], zs[i], k == 0 ? yaw[i] : rng.nextInt(256), 1 << xs[i], 1 << zs[i]);
      var low = new HashSet<Long>();
      order(g, p, 0, new int[3], 1, low);
      if (k == 0) System.out.println("Original " + low);
      else if (!low.isEmpty()) hits++;
      if (k % 100 == 0) System.out.println(k + " " + hits);
    }
  }
}
