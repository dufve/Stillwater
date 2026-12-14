package stillwater;

import static stillwater.Edge.require;
import static stillwater.Palettes.Kind.*;

import java.nio.*;

public class PatternTest {
  // Synthetic 26.4 sections with five bits, including unused high bits and a short final word.
  static ByteBuffer packet(String kinds) {
    var b = ByteBuffer.allocate(65536);
    b.putInt(1234);
    for (char kind : kinds.toCharArray()) {
      b.putInt(0);
      if (kind == 'S') {
        b.putShort((short) 0);
      } else if (kind == 'G') {
        b.put((byte) 16);
        b.position(b.position() + 8192);
      } else {
        b.put((byte) 5).put((byte) 17);
        for (int i = 0; i < 17; i++)
          b.put((byte) (i == 0 ? (kind == 'A' ? 0 : 88) : i == 1 && kind == 'A' ? 88 : i));
        for (int i = 0; i < 4096; i += 12) {
          long w = 0xf000000000000000L;
          for (int j = 0; j < 12 && j + i < 4096; j++) {
            int v = (j + i) % (kind == 'U' ? 16 : 17);
            if (kind == 'A') v = (v + 1) % 17;
            if (kind == 'X' && v > 0 && v < 3) v = 3 - v;
            w |= (long) v << (5 * j);
          }
          b.putLong(w);
        }
      }
      b.put((byte) 0).put((byte) 0x80).put((byte) 1);
    }
    b.flip().position(4);
    return b.asReadOnlyBuffer();
  }

  static Palettes.Kind classify(String kinds) {
    var b = packet(kinds);
    var p = Palettes.read(b, 0, 88);
    require(b.position() == 4);
    return p.kind();
  }

  public static void main(String[] args) {
    require(classify("AAAA") == LIVE && classify("AXXC") == LIVE);
    require(classify("CCCC") == DISK && classify("CCCG") == DISK);
    require(classify("CCCU") == MIXED && classify("CXCC") == MIXED && classify("ACCC") == MIXED);
    require(classify("SSSS") == UNKNOWN && classify("GGCC") == UNKNOWN);
    var b = packet("AAAA");
    b.limit(b.limit() - 1);
    require(Palettes.read(b, 0, 88) == Palettes.UNKNOWN);
    require(Palettes.read(packet("AAAA"), 0, 12) == Palettes.UNKNOWN);
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++)
        require(Inference.reachable(1 << x, 1 << z) == (Math.abs(x - z) <= 4));
    require(Inference.reachable(3, 1 << 5) && !Inference.reachable(3, 1 << 6));
  }
}
