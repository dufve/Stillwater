package stillwater;

import java.util.*;

final class Tables {
  record Entry(String type, int weight, int min, int max) {}

  record Profile(float probability, int weight, Entry[] entries) {
    Entry draw(long state) {
      int n = bounded(state, weight);
      for (Entry e : entries) if ((n -= e.weight) < 0) return e;
      throw new IllegalStateException();
    }

    boolean contains(String type) {
      for (var e : entries) if (e.type.equals(type)) return true;
      return false;
    }
  }

  static boolean rejected(long s, int n) {
    return (n & (n - 1)) != 0 && (s >>> 17) >= (1L << 31) - ((1L << 31) % n);
  }

  static int bounded(long s, int n) {
    return (n & (n - 1)) == 0 ? (int) (((s >>> 17) * n) >>> 31) : (int) ((s >>> 17) % n);
  }

  static final Map<String, Profile> profiles = new HashMap<>();

  static void put(String name, float p, Entry... entries) {
    int sum = 0;
    for (var e : entries) sum += e.weight;
    profiles.put(name, new Profile(p, sum, entries));
  }

  static {
    put(
        "badlands",
        0.03f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("armadillo", 6, 1, 2));
    put(
        "bamboo_jungle",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("parrot", 40, 1, 2),
        new Entry("panda", 80, 1, 2));
    put("basalt_deltas", 0.1f, new Entry("strider", 60, 1, 2));
    put("beach", 0.1f, new Entry("turtle", 5, 2, 5));
    put(
        "birch_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4));
    put(
        "cherry_grove",
        0.1f,
        new Entry("pig", 1, 1, 2),
        new Entry("rabbit", 2, 2, 6),
        new Entry("sheep", 2, 2, 4));
    put("crimson_forest", 0.1f, new Entry("strider", 60, 1, 2));
    put(
        "dappled_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("rabbit", 4, 2, 4),
        new Entry("fox", 4, 2, 4));
    put(
        "dark_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4));
    put("deep_frozen_ocean", 0.1f, new Entry("polar_bear", 1, 1, 2));
    put("desert", 0.1f, new Entry("rabbit", 12, 2, 3), new Entry("camel", 1, 1, 1));
    put(
        "eroded_badlands",
        0.03f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("armadillo", 6, 1, 2));
    put(
        "flower_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("rabbit", 4, 2, 3));
    put(
        "forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("wolf", 5, 4, 4));
    put("frozen_ocean", 0.1f, new Entry("polar_bear", 1, 1, 2));
    put("frozen_peaks", 0.1f, new Entry("goat", 5, 1, 3));
    put(
        "grove",
        0.1f,
        new Entry("wolf", 1, 1, 1),
        new Entry("rabbit", 8, 2, 3),
        new Entry("fox", 4, 2, 4));
    put("ice_spikes", 0.07f, new Entry("rabbit", 10, 2, 3), new Entry("polar_bear", 1, 1, 2));
    put("jagged_peaks", 0.1f, new Entry("goat", 5, 1, 3));
    put(
        "jungle",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("parrot", 40, 1, 2),
        new Entry("panda", 1, 1, 2));
    put("mangrove_swamp", 0.1f, new Entry("frog", 10, 2, 5));
    put(
        "meadow",
        0.1f,
        new Entry("donkey", 1, 1, 2),
        new Entry("rabbit", 2, 2, 6),
        new Entry("sheep", 2, 2, 4));
    put("mushroom_fields", 0.1f, new Entry("mooshroom", 8, 4, 8));
    put("nether_wastes", 0.1f, new Entry("strider", 60, 1, 2));
    put(
        "old_growth_birch_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4));
    put(
        "old_growth_pine_taiga",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("wolf", 8, 4, 4),
        new Entry("rabbit", 4, 2, 3),
        new Entry("fox", 8, 2, 4));
    put(
        "old_growth_spruce_taiga",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("wolf", 8, 4, 4),
        new Entry("rabbit", 4, 2, 3),
        new Entry("fox", 8, 2, 4));
    put(
        "plains",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("horse", 5, 2, 6),
        new Entry("donkey", 1, 1, 3));
    put(
        "savanna",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("horse", 1, 2, 6),
        new Entry("donkey", 1, 1, 1),
        new Entry("armadillo", 10, 2, 3));
    put(
        "savanna_plateau",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("horse", 1, 2, 6),
        new Entry("donkey", 1, 1, 1),
        new Entry("armadillo", 10, 2, 3),
        new Entry("llama", 8, 4, 4),
        new Entry("wolf", 8, 4, 8));
    put("snowy_plains", 0.07f, new Entry("rabbit", 10, 2, 3), new Entry("polar_bear", 1, 1, 2));
    put("snowy_slopes", 0.1f, new Entry("rabbit", 4, 2, 3), new Entry("goat", 5, 1, 3));
    put(
        "snowy_taiga",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("wolf", 8, 4, 4),
        new Entry("rabbit", 4, 2, 3),
        new Entry("fox", 8, 2, 4));
    put("soul_sand_valley", 0.1f, new Entry("strider", 60, 1, 2));
    put(
        "sparse_jungle",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("wolf", 8, 2, 4));
    put(
        "sunflower_plains",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("horse", 5, 2, 6),
        new Entry("donkey", 1, 1, 3));
    put(
        "swamp",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("frog", 10, 2, 5));
    put(
        "taiga",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("wolf", 8, 4, 4),
        new Entry("rabbit", 4, 2, 3),
        new Entry("fox", 8, 2, 4));
    put("warped_forest", 0.1f, new Entry("strider", 60, 1, 2));
    put(
        "windswept_forest",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("llama", 5, 4, 6));
    put(
        "windswept_gravelly_hills",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("llama", 5, 4, 6));
    put(
        "windswept_hills",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("llama", 5, 4, 6));
    put(
        "windswept_savanna",
        0.1f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("horse", 1, 2, 6),
        new Entry("donkey", 1, 1, 1),
        new Entry("armadillo", 10, 2, 3));
    put(
        "wooded_badlands",
        0.04f,
        new Entry("sheep", 12, 4, 4),
        new Entry("pig", 10, 4, 4),
        new Entry("chicken", 10, 4, 4),
        new Entry("cow", 8, 4, 4),
        new Entry("armadillo", 6, 1, 2),
        new Entry("wolf", 2, 4, 8));
  }
}
