package stillwater;

import java.nio.file.*;
import java.util.*;

public class Replay {
  public static void main(String[] args) throws Exception {
    var a = new ArrayList<Inference.Animal>();
    var f = new ArrayList<Inference.Cell>();
    for (String row : Files.readAllLines(Path.of(args[0] + ".animals"))) {
      String[] p = row.split(" ");
      a.add(
          new Inference.Animal(
              p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Integer.parseInt(p[3])));
    }
    for (String row : Files.readAllLines(Path.of(args[0] + ".floor"))) {
      String[] p = row.split(" ");
      f.add(
          new Inference.Cell(
              Integer.parseInt(p[0]),
              Integer.parseInt(p[1]),
              Integer.parseInt(p[2]),
              p[3].equals("1")));
    }
    if (args.length > 1) {
      a.subList(4, a.size()).clear();
      f.remove(0);
      var c = f.get(0);
      f.set(0, new Inference.Cell(c.x(), c.y(), c.z(), !c.bed()));
    }
    long start = System.nanoTime();
    var r = Inference.solve(a, f, System.out::println);
    System.out.println(args[0] + " " + (System.nanoTime() - start) / 1000000 + " ms | " + r);
    if (args.length == 1
        ? (r == null || r.seed() != Long.parseLong(Path.of(args[0]).getFileName().toString()))
        : r != null) throw new AssertionError();
  }
}
