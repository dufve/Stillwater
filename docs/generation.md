# How it works

## Reading a spawn

Stillwater saves the first tracking packet it sees for each animal UUID. It keeps up to 256 animals. The packet supplies double-precision coordinates and a byte for each rotation. The solver uses horizontal position and body yaw. Movement, pitch, head direction and the timing of the chunk delivery help decide what to try first.

During world generation, Minecraft chooses integer positions inside a chunk. It moves some of them inward to make room for the animal. A wide animal near an edge may have several possible starting positions. Stillwater tries each legal position.

## Finding a seed

For the equations and a worked example with two pandas and a sheep, see [The math behind Stillwater](math.md).

1. Group animals by species and chunk. Try different orders and subsets in case a group includes unrelated animals.
2. Use the positions and yaw bytes to constrain Minecraft's 48-bit random number generator. The lattice search in `Inference.java` reduces the basis and uses integer bounds to enumerate states that fit the observations.
3. Check each state against the expected movements between animals. When biome data is available, also check the species selection and group size. The vanilla spawn tables in `Tables.java` come from the Java 26.4 biome definitions.
4. Reverse the chunk decoration calculation to recover possible lower 48 bits of the world seed. Depending on the chunk coordinates, some bits can be checked earlier than others.
5. Try seeds that Java's random seed generator could produce and small signed seeds first. For supported traces, search the remaining upper 16 bits if needed.
6. Predict bedrock at Y −63 through −60 in up to nine loaded chunks. Stop at the first seed that matches every sampled block. At least 1,024 samples are required.

The same code runs in singleplayer and multiplayer. It doesn't read the world save, call the integrated server or run `/seed`.

## Reading the results

The packs view runs a separate simulation after the seed is found. A row showing **Panda 2/2** means both predicted pandas matched recorded positions and yaw. Hover to see the attempted positions before width adjustment. One recorded animal can match at most one slot.

This simulation assumes successful placements. Failed placements or movement can leave gaps. A match supports the predicted group but doesn't prove when the animals appeared.

The chunks view tracks up to 32,768 positions since login or respawn. A resend means the chunk arrived again while loaded. A reload means the client received a forget packet before the chunk returned.

## Limits

Only the Overworld is searched. The solver tries up to 24 subsets per group size and retry pass. Within a pair, triple or quartet, the search allows one boundary redraw in total. For two consecutive groups of different species, it also tries up to three redraws after the second member of the first group. A pair search can take minutes. Without a known biome table, the pair search can miss arbitrary numeric seeds.

The fixtures in `src/test/data` are pre-tick snapshots. Each animal row holds species, X, Z and packed yaw. Each floor row holds X, Y, Z and a bedrock flag. The filenames give the expected answers for the tests. The solver receives only the rows.

## Chunk history

The vanilla 26.4 server keeps the last update and inhabited time in its save data. The client never receives those fields in the chunk packet. It does receive a useful side effect of how the server stores blocks.

1. In memory, a section starts with a palette of block states. New entries can appear as terrain is built. Air can remain at slot zero even when the first block is bedrock.
2. On the network, `ClientboundLevelChunkPacketData` calls `LevelChunkSection.write`. `PalettedContainer.write` sends the current palette.
3. For storage, `SerializableChunkData` uses `PalettedContainer.pack`. The latter rebuilds a local palette in order of first use, scanning X fastest, then Z, then Y. Unused states disappear. After a reload, this order often survives in the packet. Saving alone leaves the resident palette intact.

[Palettes.java](../src/main/java/stillwater/Palettes.java) checks Y −64 through −1 on a separate view of the packet buffer. It requires bedrock at the first position and at least three usable local palettes, including the bottom one. Single-state sections and direct registry storage provide no ordering evidence.

| Output | Observed pattern |
| --- | --- |
| Generation | Bottom palette starts with air and at least three sections fail the scan-order test. |
| Disk | Every usable section passes the scan-order test. |
| Mixed | Neither rule fits. Deep edits after loading can do this. |
| Unknown | Insufficient evidence, unexpected layout or unsupported dimension. |

The thresholds are heuristics. A chunk generated long ago can stay resident. A new chunk can be unloaded immediately. Palette resizing, pre-generation, server plugins and packet rewriting can all change these results. The solver uses the pattern only for search priority. It still checks the seed against bedrock. A client reload in the history means a forget packet followed by another delivery, regardless of disk activity.

## Pack evidence

Before a result, `/stillwater packs` lists same-species observations in the same chunk with at least one possible spawn step. The hover text counts possible pairs and those received within two client ticks. Several pairs can share an animal. Timing is descriptive because packets can be batched. The count shown as seen includes all eligible observations of that species in the chunk.

During the search, **fit spawn rolls** means a three- or four-animal subset matched the modeled random draws and produced a lower 48-bit candidate. The biome gate is weaker if the table is unavailable. The absence of that label can simply mean the solver hasn't tried that subset. After verification the command switches to predicted spawns. None of these checks establishes an animal's age.

## Vanilla checks

I compared 9 by 9 areas around spawn in two vanilla Java 26.4 worlds. I captured the server's serialized section bytes before gameplay ticks, closed the server and loaded the same chunk files in a second process. The table counts chunks, with each coordinate measured twice.

| Seed | Generation pattern on first capture | Disk pattern after restart |
| --- | ---: | ---: |
| 8123210195 | 81/81 | 81/81 |
| 93427021655544 | 81/81 | 81/81 |

All four sections failed the order check on first capture and passed on reload. These two neighborhoods share the same vanilla settings. The results don't give an error rate for live servers. For all 18 creatures recorded initially, the saved entity data matched the original UUID, species, position, packed body yaw, pitch and motion. The reload harness didn't return tracked animals, so that comparison used saved NBT. The client mod never opens these files.

[AgeSurvey.java](survey/AgeSurvey.java) is the standalone capture program. Compile it against the unpacked vanilla 26.4 server and its bundled libraries using JDK 25. Run in an empty scratch directory twice with the same seed and separate output folders, for example `AgeSurvey 8123210195 first` and `AgeSurvey 8123210195 reload`. Keep the generated `temp` directory between runs. [SurveyResult.java](survey/SurveyResult.java) reads those folders using the vanilla registry IDs printed by the harness. Run the following from the repository after building, replacing the paths with your capture directories.

```sh
javac -cp build/Stillwater-0.6.0.jar -d build/tests docs/survey/SurveyResult.java docs/YawControl.java
java -cp build/Stillwater-0.6.0.jar:build/tests stillwater.SurveyResult /path/to/first /path/to/reload
java -cp build/Stillwater-0.6.0.jar:build/tests stillwater.YawControl
```

[YawControl.java](YawControl.java) holds the four forest pig positions from [this recording](../src/test/data/-6823499005553.animals) fixed. It uses chunk origin zero so that the decoration value equals the lower seed word. The original yaw bytes admitted one decoration value. Replacing the four bytes independently with uniform draws from Java Random seeded with 715 gave zero matches in 1,000 trials, allowing one boundary redraw. This measures one geometry under an artificial rotation model. Animals can retain their original rotations indefinitely, and smaller groups are less selective.
