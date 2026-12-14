package stillwater;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class Session {
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("Stillwater");
  private final History history = new History();

  private record Contact(
      String type,
      double x,
      double y,
      double z,
      float width,
      int yaw,
      int head,
      int pitch,
      double speed,
      int tick,
      int cx,
      int cz,
      String delivery,
      int delay,
      Palettes pattern,
      int penalty) {}

  private final Map<UUID, Contact> arrivals = new LinkedHashMap<>();
  private int repeated;

  public void receive(ClientboundLevelChunkWithLightPacket p) {
    var level = Minecraft.getInstance().level;
    Palettes pattern = Palettes.UNKNOWN;
    if (level != null && level.dimension() == Level.OVERWORLD && level.getMinY() == -64) {
      var buf = p.chunkData().getReadBuffer();
      try {
        pattern =
            Palettes.read(
                buf.nioBuffer(),
                Block.getId(Blocks.AIR.defaultBlockState()),
                Block.getId(Blocks.BEDROCK.defaultBlockState()));
      } finally {
        buf.release();
      }
    }
    history.receive(p.x(), p.z(), age, pattern);
  }

  public void forget(int x, int z) {
    history.forget(x, z);
  }

  private static int packed(float angle) {
    return Math.round(angle * 256f / 360f) & 255;
  }

  private String biome(Contact a) {
    var level = Minecraft.getInstance().level;
    if (level == null) return "";
    var chunk = level.getChunkSource().getChunk(a.cx, a.cz, false);
    if (chunk == null) return "";
    return chunk
        .getBiome(a.cx * 16, level.getMaxY(), a.cz * 16)
        .unwrapKey()
        .map(k -> k.identifier().getPath())
        .orElse("");
  }

  private void chunks(ClientPacketListener listener) {
    var player = Minecraft.getInstance().player;
    if (player == null) return;
    var pos = player.chunkPosition();
    var c = history.get(pos.x(), pos.z());
    int live = 0, disk = 0;
    for (var v : history.chunks.values()) {
      if (v.pattern.kind() == Palettes.Kind.LIVE) live++;
      if (v.pattern.kind() == Palettes.Kind.DISK) disk++;
    }
    say(
        listener,
        history.chunks.size()
            + " chunks seen, "
            + live
            + " with generation pattern, "
            + disk
            + " with disk pattern, "
            + (history.chunks.size() - live - disk)
            + " unclear. Ignored "
            + repeated
            + " repeat sightings.");
    say(
        listener,
        "Chunk "
            + pos.x()
            + ", "
            + pos.z()
            + " · "
            + (c == null
                ? "no record"
                : c.pattern.describe() + ", " + c.label() + ", first tick " + c.first)
            + ". Age unknown.");
  }

  private int age, last, processed, serial;
  private boolean done, announced, waiting;
  private Thread task;
  private long started;

  private long elapsed() {
    return (System.nanoTime() - started) / 1_000_000;
  }

  private int verbosity = 1, blocks;
  private Inference.Result answer;
  private List<Packs.Match> packs = List.of();
  private String phase = "Listening";
  private long solvedMs;
  private final Deque<String> trace = new ArrayDeque<>();

  private void say(ClientPacketListener listener, String s) {
    tell(listener, Component.literal(s));
  }

  private void progress(ClientPacketListener listener, String text) {
    if (trace.size() == 32) trace.removeFirst();
    trace.addLast(text);
    if (verbosity == 2) say(listener, text);
  }

  private void show(ClientPacketListener listener) {
    if (answer == null) {
      say(listener, "No verified seed yet.");
      return;
    }
    tell(listener, Chat.seed(answer.seed(), solvedMs));
  }

  private void explain(ClientPacketListener listener) {
    if (answer == null) {
      if (trace.isEmpty())
        say(listener, "Waiting for a group of animals with matching spawn positions.");
      else say(listener, trace.getLast());
      return;
    }
    var summary =
        Component.literal("Used " + answer.group() + ".")
            .append(
                Chat.muted(
                    String.format(
                        Locale.ROOT, "\nAll %,d bedrock checks matched.", answer.checked())))
            .append(Chat.muted("\nFinal search · " + answer.method()));
    if (!packs.isEmpty()) summary.append("  ").append(Chat.link("View packs", "packs"));
    tell(listener, summary);
  }

  private static boolean onGrid(Contact a) {
    return Inference.mask(a.x, a.width) != 0 && Inference.mask(a.z, a.width) != 0;
  }

  private record Nearby(String species, int x, int z) {}

  private final Map<Nearby, Integer> compatible = new HashMap<>();

  private List<Component> candidates() {
    Map<Nearby, List<Contact>> groups = new LinkedHashMap<>();
    for (var a : arrivals.values()) {
      if (!onGrid(a)) continue;
      var profile = Tables.profiles.get(biome(a));
      if (profile != null
          && Arrays.stream(profile.entries())
              .noneMatch(e -> e.type().equals(a.type) && e.max() >= 2)) continue;
      groups.computeIfAbsent(new Nearby(a.type, a.cx, a.cz), key -> new ArrayList<>()).add(a);
    }
    var rows = new ArrayList<Component>();
    for (var item : groups.entrySet()) {
      var key = item.getKey();
      var contacts = item.getValue();
      int links = 0, together = 0;
      for (int i = 0; i < contacts.size(); i++)
        for (int j = 0; j < i; j++) {
          var a = contacts.get(i);
          var b = contacts.get(j);
          if (Inference.reachable(Inference.mask(a.x, a.width), Inference.mask(b.x, b.width))
              && Inference.reachable(Inference.mask(a.z, a.width), Inference.mask(b.z, b.width))) {
            links++;
            if (Math.abs(a.tick - b.tick) <= 2) together++;
          }
        }
      int fit = compatible.getOrDefault(key, 0);
      if (links > 0)
        rows.add(
            Chat.detail(
                    Chat.name(key.species)
                        + "  "
                        + contacts.size()
                        + " seen"
                        + (fit == 0 ? "" : " · " + fit + " fit spawn rolls"),
                    links
                        + " possible one-step pairs, "
                        + together
                        + " seen within two ticks.\n"
                        + contacts.getFirst().pattern.describe()
                        + " at first sighting.\nShared pack unconfirmed.")
                .append(Chat.muted("  Chunk " + key.x + ", " + key.z)));
    }
    return rows;
  }

  private void page(ClientPacketListener listener, String action, String[] parts) {
    boolean animals = action.equals("animals");
    boolean preview = !animals && answer == null;
    var nearby = preview ? candidates() : List.<Component>of();
    int count = animals ? arrivals.size() : preview ? nearby.size() : packs.size();
    if (count == 0) {
      say(
          listener,
          animals
              ? "No animals recorded yet."
              : preview
                  ? "No animals fit a shared spawn step yet."
                  : "No packs matched the predicted spawns.");
      return;
    }
    int pages = (count + 4) / 5;
    int page = 1;
    try {
      if (parts.length > 2) page = Integer.parseInt(parts[2]);
    } catch (NumberFormatException ignored) {
      page = 0;
    }
    if (page < 1 || page > pages || parts.length > 3) {
      say(listener, "Choose a page from 1 to " + pages + ".");
      return;
    }
    var body =
        Component.literal(animals ? "Animals" : preview ? "Possible packs" : "Predicted packs")
            .append(Chat.muted("  " + page + "/" + pages));
    if (page > 1) body.append("  ").append(Chat.link("Back", action + " " + (page - 1)));
    if (page < pages) body.append("  ").append(Chat.link("Next", action + " " + (page + 1)));
    if (animals) {
      arrivals.values().stream()
          .skip(5L * (page - 1))
          .limit(5)
          .forEach(
              a -> {
                String label =
                    String.format(
                        Locale.ROOT, "%s  %.1f, %.1f, %.1f", Chat.name(a.type), a.x, a.y, a.z);
                String info =
                    String.format(
                        Locale.ROOT,
                        "X %.3f   Y %.3f   Z %.3f\nBody yaw %d   Head yaw %d   Pitch %d\n%s%s",
                        a.x,
                        a.y,
                        a.z,
                        a.yaw,
                        a.head,
                        a.pitch,
                        Chat.name(a.delivery),
                        a.delay < 0 ? "" : " +" + a.delay + " ticks");
                info +=
                    "\n"
                        + a.pattern.describe()
                        + "\n"
                        + (onGrid(a) ? "Spawn position fits" : "Outside spawn positions")
                        + (a.pitch != 0 || a.head != a.yaw || a.speed > 1e-6
                            ? " · movement or turn"
                            : "");
                body.append("\n")
                    .append(Chat.detail(label, info))
                    .append(Chat.muted("  " + Chat.name(biome(a))));
              });
    } else if (preview) {
      nearby.stream().skip(5L * (page - 1)).limit(5).forEach(row -> body.append("\n").append(row));
    } else {
      packs.stream()
          .skip(5L * (page - 1))
          .limit(5)
          .forEach(
              p ->
                  body.append("\n")
                      .append(
                          Chat.detail(
                              Chat.name(p.species()) + "  " + p.matched() + "/" + p.total(),
                              p.details()))
                      .append(
                          Chat.muted("  Chunk " + p.x() + ", " + p.z() + "  Group " + p.index())));
    }
    tell(listener, body.append(Chat.muted("\nHover for details.")));
  }

  public void command(ClientPacketListener listener, String command) {
    String[] parts = command.strip().toLowerCase(Locale.ROOT).split("\\s+");
    String action = parts.length < 2 ? "help" : parts[1];
    if (parts.length > 2 && !List.of("animals", "packs", "log").contains(action)) {
      tell(listener, Chat.help());
      return;
    }
    switch (action) {
      case "packs", "animals" -> page(listener, action, parts);
      case "chunks" -> chunks(listener);
      case "status" ->
          say(
              listener,
              String.format(
                  Locale.ROOT,
                  "%s. %d animals recorded. %,d blocks sampled.",
                  phase,
                  arrivals.size(),
                  blocks));
      case "seed" -> show(listener);
      case "why" -> explain(listener);
      case "log" -> {
        var levels = LocalCommands.LEVELS;
        int v = parts.length == 3 ? levels.indexOf(parts[2]) : -1;
        if (v < 0) {
          say(
              listener,
              "Chat is set to " + levels.get(verbosity) + ". Choose quiet, normal or debug.");
          return;
        }
        verbosity = v;
        say(listener, "Chat set to " + levels.get(v) + ".");
      }
      case "stop" -> {
        stop();
        task = null;
        phase = "Stopped";
        tell(listener, Component.literal("Search stopped.  ").append(Chat.link("Resume", "retry")));
      }
      case "retry" -> {
        stop();
        task = null;
        done = false;
        waiting = false;
        announced = false;
        answer = null;
        blocks = 0;
        packs = List.of();
        trace.clear();
        processed = -1;
        started = System.nanoTime();
        phase = "Listening";
        say(listener, "Search restarted with the animals already recorded.");
      }
      default -> tell(listener, Chat.help());
    }
  }

  public void stop() {
    done = true;
    serial++;
    if (task != null) task.interrupt();
  }

  public void observe(ClientboundAddEntityPacket p) {
    if (done || p.getType().getCategory() != MobCategory.CREATURE) return;
    if (arrivals.containsKey(p.getUUID())) {
      repeated++;
      return;
    }
    int cx = (int) Math.floor(p.getX()) >> 4, cz = (int) Math.floor(p.getZ()) >> 4;
    var c = history.get(cx, cz);
    int delta = c == null ? -1 : age - c.last;
    int yaw = packed(p.getYRot()), head = packed(p.getYHeadRot()), pitch = packed(p.getXRot());
    double speed = p.getMovement().lengthSqr();
    Palettes pattern = c == null ? Palettes.UNKNOWN : c.pattern;
    int penalty =
        pattern.kind().penalty
            + (c == null ? 1 : c.deliveries > 1 ? 4 : delta > 20 ? 2 : 0)
            + (pitch == 0 ? 0 : 2)
            + (speed > 1e-6 ? 2 : 0)
            + (head == yaw ? 0 : 1)
            + (p.getY() == Math.rint(p.getY()) ? 0 : 1);
    var a =
        new Contact(
            BuiltInRegistries.ENTITY_TYPE.getKey(p.getType()).getPath(),
            p.getX(),
            p.getY(),
            p.getZ(),
            p.getType().getWidth(),
            yaw,
            head,
            pitch,
            speed,
            age,
            cx,
            cz,
            c == null ? "unseen" : c.label(),
            delta,
            pattern,
            penalty);
    arrivals.put(p.getUUID(), a);
    if (arrivals.size() > 256) arrivals.remove(arrivals.keySet().iterator().next());
    last = age;
    processed = -1;
  }

  private void tell(ClientPacketListener listener, Component text) {
    var client = Minecraft.getInstance();
    if (client.player != null && client.getConnection() == listener && client.level != null)
      client.player.sendSystemMessage(
          Component.literal("[Stillwater] ")
              .withStyle(net.minecraft.ChatFormatting.AQUA)
              .append(
                  Component.empty().withStyle(net.minecraft.ChatFormatting.WHITE).append(text)));
  }

  public void tick(ClientPacketListener listener) {
    if (done) {
      age++;
      return;
    }
    var client = Minecraft.getInstance();
    var level = client.level;
    if (level == null
        || client.player == null
        || client.getConnection() != listener
        || level.dimension() != Level.OVERWORLD) return;
    if (++age == 1) {
      started = System.nanoTime();
      if (verbosity == 2) say(listener, "Listening for animal spawns.");
      LOG.info("Listening for Overworld spawn packets");
    }
    if (age == 120 && !announced && verbosity > 0) {
      tell(listener, Component.literal("Waiting for nearby animals. You can keep playing."));
    }
    if (processed >= 0 || arrivals.size() < 2 || age - last < 3 && age % 40 != 0) return;
    if (task != null) {
      if (age - last < 8 && age % 40 != 0) return;
      serial++;
      task.interrupt();
      task = null;
    }
    var center = client.player.chunkPosition();
    var cells = new ArrayList<Inference.Cell>(9216);
    var pos = new BlockPos.MutableBlockPos();
    if (level.getMinY() != -64) return;
    for (int dx = -1; dx <= 1; dx++)
      for (int dz = -1; dz <= 1; dz++) {
        int cx = center.x() + dx, cz = center.z() + dz;
        var chunk = level.getChunkSource().getChunk(cx, cz, false);
        if (chunk == null) continue;
        for (int y = -63; y <= -60; y++)
          for (int z = cz * 16; z < cz * 16 + 16; z++)
            for (int x = cx * 16; x < cx * 16 + 16; x++) {
              cells.add(
                  new Inference.Cell(
                      x, y, z, chunk.getBlockState(pos.set(x, y, z)).is(Blocks.BEDROCK)));
            }
      }
    if (cells.size() < 1024) return;
    var animals = new ArrayList<Inference.Animal>();
    for (var a : arrivals.values()) {
      String biome = biome(a);
      animals.add(new Inference.Animal(a.type, a.x, a.z, a.yaw, a.width, biome, a.penalty));
      if (verbosity == 2) LOG.info("{} | biome {}", a, biome);
    }
    processed = animals.size();
    compatible.clear();
    int run = ++serial;
    phase = "Searching";
    blocks = cells.size();
    if (!announced && verbosity > 0) {
      tell(
          listener,
          Component.literal("Checking " + animals.size() + " animals.  ")
              .append(Chat.link("Help", "help")));
      announced = true;
    }
    LOG.info(
        "+{} ms | pass {} | {} animals, {} floor blocks",
        elapsed(),
        run,
        animals.size(),
        cells.size());
    task =
        Thread.ofPlatform()
            .daemon()
            .name("Stillwater inference")
            .start(
                () -> {
                  try {
                    var result =
                        Inference.solve(
                            animals,
                            cells,
                            s -> {
                              LOG.info("+{} ms | pass {} | {}", elapsed(), run, s);
                              client.execute(
                                  () -> {
                                    if (!done && serial == run) progress(listener, s);
                                  });
                            },
                            (g, n) ->
                                client.execute(
                                    () -> {
                                      if (!done && serial == run)
                                        compatible.merge(
                                            new Nearby(g.type(), g.x() >> 4, g.z() >> 4),
                                            n,
                                            Math::max);
                                    }));
                    client.execute(
                        () -> {
                          if (done || serial != run) return;
                          task = null;
                          if (result == null) {
                            LOG.info(
                                "+{} ms | No verified result, listening for more arrivals",
                                elapsed());
                            phase = "Waiting for more observations";
                            if (!waiting && processed >= 0 && verbosity > 0) {
                              waiting = true;
                              tell(
                                  listener,
                                  Component.literal("No match yet. Waiting for more animals."));
                            }
                            return;
                          }
                          done = true;
                          answer = result;
                          solvedMs = elapsed();
                          phase = "Verified";
                          packs = Packs.describe(result.seed(), animals);
                          for (var line : packs) LOG.info("Spawn replay | {}", line);

                          LOG.info(
                              "+{} ms | Seed {} | {} | {} | {} floor matches",
                              solvedMs,
                              result.seed(),
                              result.group(),
                              result.method(),
                              result.checked());
                          if (verbosity == 2) explain(listener);
                          show(listener);
                        });
                  } catch (java.util.concurrent.CancellationException ignored) {
                  } catch (RuntimeException ex) {
                    LOG.error("Seed calculation failed", ex);
                    client.execute(
                        () -> {
                          if (!done && serial == run) {
                            task = null;
                            phase = "Calculation failed";
                            tell(
                                listener,
                                Component.literal("Calculation failed. See logs/latest.log."));
                          }
                        });
                  }
                });
  }
}
