import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.*;
import net.minecraft.server.packs.repository.*;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.util.Util;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.*;

public class AgeSurvey {
  public static void main(String[] args) throws Exception {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
    var storage = LevelStorageSource.createDefault(Path.of("temp")).createAccess("check" + args[0]);
    var packs = ServerPacksSource.createVanillaTrustedRepository();
    packs.reload();
    var config =
        new WorldLoader.InitConfig(
            new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true),
            Commands.CommandSelection.DEDICATED,
            LevelBasedPermissionSet.OWNER);
    var opts = new WorldOptions(Long.parseLong(args[0]), true, false);
    var levelSettings =
        new LevelSettings(
            "Survey",
            GameType.SURVIVAL,
            LevelSettings.DifficultySettings.DEFAULT,
            false,
            WorldDataConfiguration.DEFAULT);
    WorldStem stem =
        Util.<WorldStem>blockUntilDone(
                ex ->
                    WorldLoader.load(
                        config,
                        c -> {
                          var worlds =
                              c.datapackWorldRegistries()
                                  .lookupOrThrow(Registries.WORLD_PRESET)
                                  .getOrThrow(WorldPresets.NORMAL)
                                  .value()
                                  .createWorldDimensions();
                          var dims =
                              worlds.bake(
                                  new MappedRegistry<>(
                                          Registries.LEVEL_STEM,
                                          com.mojang.serialization.Lifecycle.stable())
                                      .freeze());
                          var meta =
                              new PrimaryLevelData(
                                  levelSettings, dims.specialWorldProperty(), dims.lifecycle());
                          return new WorldLoader.DataLoadOutput<>(
                              new LevelDataAndDimensions.WorldDataAndGenSettings(
                                  meta, new WorldGenSettings(opts, worlds)),
                              dims.dimensionsRegistryAccess());
                        },
                        WorldStem::new,
                        Util.backgroundExecutor(),
                        ex))
            .get();
    var ctor = GameTestServer.class.getDeclaredConstructors()[0];
    ctor.setAccessible(true);
    var server =
        (GameTestServer)
            ctor.newInstance(
                Thread.currentThread(), storage, packs, stem, Optional.empty(), false, 1);
    var init = GameTestServer.class.getDeclaredMethod("initServer");
    init.setAccessible(true);
    init.invoke(server);
    var level = server.overworld();
    System.out.println("SEED " + level.getSeed());
    var origin = level.getRespawnData().pos();
    int cx = origin.getX() >> 4, cz = origin.getZ() >> 4;
    System.out.println("Center " + origin);
    Path dir = Files.createDirectories(Path.of(args[1]));
    for (int k = 0; k <= 4; k++)
      for (int i = -k; i <= k; i++)
        for (int j = -k; j <= k; j++) {
          if (Math.max(Math.abs(i), Math.abs(j)) != k) continue;
          var chunk = level.getChunk(cx + i, cz + j);
          var p = new net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData(chunk);
          var buf = p.getReadBuffer();
          byte[] bytes = new byte[buf.readableBytes()];
          buf.readBytes(bytes);
          Files.write(dir.resolve((cx + i) + "_" + (cz + j) + ".bin"), bytes);
          if (i == k && j == k) System.out.println("Ring " + k);
        }
    try (var w = new java.io.PrintWriter(dir.resolve("animals.txt").toFile())) {
      for (var e : level.getAllEntities()) {
        if (e.getType().getCategory() != net.minecraft.world.entity.MobCategory.CREATURE) continue;
        w.println(
            e.getUUID()
                + " "
                + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .getKey(e.getType())
                    .getPath()
                + " "
                + e.getX()
                + " "
                + e.getY()
                + " "
                + e.getZ()
                + " "
                + (net.minecraft.util.Mth.packDegrees(e.getYRot()) & 255)
                + " "
                + (net.minecraft.util.Mth.packDegrees(e.getYHeadRot()) & 255)
                + " "
                + e.getXRot()
                + " "
                + e.getDeltaMovement().lengthSqr()
                + " "
                + e.getId());
      }
    }
    System.out.println(
        "AIR_ID "
            + Block.getId(Blocks.AIR.defaultBlockState())
            + " BED_ID "
            + Block.getId(Blocks.BEDROCK.defaultBlockState()));
    server.close();
    System.exit(0);
  }
}
