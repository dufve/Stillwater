package stillwater;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Read the four lowest 26.4 Overworld sections from a private view of the packet. */
record Palettes(Kind kind, int checked, int ordered) {
  enum Kind {
    LIVE("generation pattern", 0),
    DISK("disk pattern", 2),
    MIXED("mixed pattern", 1),
    UNKNOWN("unknown", 1);
    final String label;
    final int penalty;

    Kind(String label, int penalty) {
      this.label = label;
      this.penalty = penalty;
    }
  }

  static final Palettes UNKNOWN = new Palettes(Kind.UNKNOWN, 0, 0);

  String describe() {
    return kind.label + (checked == 0 ? "" : " (" + ordered + "/" + checked + " in scan order)");
  }

  private static int id(ByteBuffer b) {
    int value = 0;
    for (int shift = 0; shift <= 28; shift += 7) {
      int v = Byte.toUnsignedInt(b.get());
      if (shift == 28 && v > 7) throw new IllegalArgumentException();
      value |= (v & 127) << shift;
      if (v < 128) return value;
    }
    throw new IllegalArgumentException();
  }

  static Palettes read(ByteBuffer source, int air, int bedrock) {
    var b = source.duplicate().order(ByteOrder.BIG_ENDIAN);
    int checked = 0, ordered = 0;
    boolean airFirst = false;
    try {
      for (int section = 0; section < 4; section++) {
        b.getInt(); // Nonempty block and fluid counts
        for (int layer = 0; layer < 2; layer++) {
          int bits = Byte.toUnsignedInt(b.get());
          if (bits == 0) {
            if (section == 0 && layer == 0) return UNKNOWN;
            id(b);
            continue;
          }
          if (bits > 32) return UNKNOWN;
          int count = bits <= 8 ? id(b) : 0;
          if (bits <= 8 && (count < 1 || count > (1 << bits))) return UNKNOWN;
          int per = 64 / bits, words = (4096 + per - 1) / per;
          int first = -1, floor = -1;
          for (int i = 0; i < count; i++) {
            int state = id(b);
            if (i == 0) first = state;
            if (state == bedrock) floor = i;
          }
          if (layer != 0 || count < 2) {
            if (section == 0 && layer == 0) return UNKNOWN;
            b.position(b.position() + words * 8);
            continue;
          }
          checked++;
          if (section == 0) {
            int index = (int) b.getLong(b.position()) & ((1 << bits) - 1);
            if (index != floor) return UNKNOWN;
            airFirst = first == air;
          }
          // First occurrences must be 0,1,...,count-1 with no unused entries.
          int next = 0;
          for (int w = 0; w < words; w++) {
            long word = b.getLong();
            for (int i = 0; i < per && w * per + i < 4096; i++, word >>>= bits) {
              int v = (int) word & ((1 << bits) - 1);
              if (v >= count) return UNKNOWN;
              if (v == next) next++;
              else if (v > next) next = -1;
            }
          }
          if (next == count) ordered++;
        }
      }
    } catch (java.nio.BufferUnderflowException | IllegalArgumentException ex) {
      return UNKNOWN;
    }
    if (checked < 3) return UNKNOWN;
    Kind kind =
        airFirst && checked - ordered >= 3
            ? Kind.LIVE
            : ordered == checked ? Kind.DISK : Kind.MIXED;
    return new Palettes(kind, checked, ordered);
  }
}
