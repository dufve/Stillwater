package stillwater;

import java.nio.*;
import java.nio.file.*;
import java.util.*;

public class SurveyResult {
  public static void main(String[] args) throws Exception {
    for (String dir : args) {
      Map<Palettes, Integer> m = new HashMap<>();
      try (var paths = Files.list(Path.of(dir))) {
        for (var f : paths.filter(p -> p.toString().endsWith(".bin")).toList()) {
          var b = ByteBuffer.wrap(Files.readAllBytes(f));
          m.merge(Palettes.read(b, 0, 88), 1, Integer::sum);
        }
      }
      System.out.println(dir + " " + m);
    }
  }
}
