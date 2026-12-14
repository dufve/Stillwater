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
