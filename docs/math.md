# The math behind Stillwater

In [one recorded world](../src/test/data/8123210195.animals), two pandas leave **3,733 possible chunk decoration values** if the first movement stays inside the chunk. Allow one boundary redraw and another **407** values fit. Together they give **4,140 distinct values**.

Adding a sheep from the next group leaves two possible lower 48-bit seeds. Both produce the same decoration value. Checking all 131,072 full seeds implied by those two roots against the [bedrock snapshot](../src/test/data/8123210195.floor) leaves one match.

The counts above describe specific draw schedules. Section 3 compares them with probability estimates. Section 8 shows how to reproduce them.

This guide follows Stillwater 0.6.0 for Java Edition 26.4. The example uses a snapshot taken before the animals moved. The [companion program](Trace.java) repeats the calculation. The last section gives the commands to run it.

- [1. Read the observations](#1-read-the-observations)
- [2. Reconstruct the random draws](#2-reconstruct-the-random-draws)
- [3. Count the information](#3-count-the-information)
- [4. Recover the generator state with a lattice](#4-recover-the-generator-state-with-a-lattice)
- [5. Reverse the chunk decoration formula](#5-reverse-the-chunk-decoration-formula)
- [6. Find the upper 16 bits](#6-find-the-upper-16-bits)
- [7. Predict bedrock](#7-predict-bedrock)
- [8. Check the calculation](#8-check-the-calculation)

## 1. Read the observations

The first relevant records are in chunk `(2,2)`. The last column is the unsigned body rotation byte. It is not an angle in degrees.

| Animal | World X | World Z | Local X | Local Z | Yaw byte |
| --- | ---: | ---: | ---: | ---: | ---: |
| Panda | 34 | 41 | 2 | 9 | 113 |
| Panda | 36 | 45 | 4 | 13 | 120 |
| Sheep | 35 | 47 | 3 | 15 | 136 |
| Sheep | 36 | 45 | 4 | 13 | 32 |
| Sheep | 35 | 44 | 3 | 12 | 244 |
| Sheep | 37 | 43 | 5 | 11 | 21 |

The second panda and second sheep occupy the same horizontal position. Sorting by distance alone would be misleading. Stillwater tries both panda orders and each sheep as a possible first member of the next group.

### From world coordinates to possible spawn positions

For a coordinate `p`, the chunk index is `⌊p/16⌋` and its block origin is `O=16⌊p/16⌋`. Use floor division even for negative values. For example, `p=-1` belongs to the chunk starting at `-16`.

The generator chooses an integer `i` from 0 through 15, then constrains the position using the entity type's width `b`. The client sees the server's tracking position, which may have changed since that calculation.

![Equation 1](equations/01.svg)

[`mask`](../src/main/java/stillwater/Inference.java) keeps every possible integer in a 16-bit mask.

![Equation 2](equations/02.svg)

With `O=-16` and `b=1.4`, both `i=0` and `i=1` give `-14.6`. The mask is `1+2=3`. Picking either integer immediately could discard the answer. A zero mask on either axis rules out the observation. Older test files omit widths, so the offline reader allows a few extra edge cases.

For an angle `θ` already decoded from a signed packet byte, [`Session`](../src/main/java/stillwater/Session.java) recovers the byte as

![Equation 3](equations/03.svg)

This rounding reverses packet decoding. It does not describe the original quantization of an arbitrary angle. One bin spans `360/256=1.40625` degrees. Only body yaw enters the inverse calculation. Head yaw, pitch and velocity help order the observations.

### Which animals get tried first?

The client keeps the first observation per retained UUID. It sorts observations by increasing penalty. Write `[P]` for 1 when `P` holds and 0 otherwise.

![Equation 4](equations/04.svg)

`C` is 1 if no chunk delivery is on record, 4 for a repeated delivery, 2 for a first delivery more than 20 client ticks before the animal, and 0 otherwise. The palette penalty `B` is 0 for the generation pattern, 2 for the disk pattern and 1 for mixed or unknown. See [Chunk history](generation.md#chunk-history) for the packet experiment. These are scheduling choices. They contribute **zero assumed seed bits**. A first delivery tells us when the client saw the chunk, not when the server generated it.

For a section with `m` local palette entries, let `i_j` be the palette index of block `j=x+16z+256y` using section-local coordinates. Start at `n_0=0` and scan all 4,096 indices.

![Equation 5](equations/05.svg)

The failure state stays at `-1` since every index is nonnegative. The section passes exactly when `n_4096=m`. This catches unused entries as well as an unexpected first occurrence. The four sections share a save history, so counting them as four independent trials would overstate the evidence.

Within a group, write the sorted penalties as `P_(1)≤P_(2)≤…`. For a subset size `k∈{3,4}`, groups with smaller `P_(k)` go first, with bit delay breaking ties. Mixed groups use the second penalty when available, otherwise the first. The pair fallback multiplies its displacement and bit-delay cost estimate by `1+P_(2)`. The subset cap still applies.

For a proposed step, let `A,B` be the two possible coordinate sets along one axis after reversing width clamping. The exact one-axis test is

![Equation 6](equations/06.svg)

The solver expands a 16-bit mask with shifts and tests for overlap on both axes. A redraw uses the first animal as its origin. A matching pair alone cannot establish that an entire sequence works. The generator replay checks the actual draws.

## 2. Reconstruct the random draws

### Integer conventions

Write `[x]_k=x mod 2^k` for the least nonnegative residue. For signed Java values use

![Equation 7](equations/07.svg)

`⊕` is bitwise XOR, `∨` is bitwise OR and `hi_r(s)=⌊[s]_48/2^(48-r)⌋` takes the high `r` bits of a 48-bit state. `W` is the full world seed, `w=[W]_48`, and `D` is the low 48 bits of the decoration value passed to the animal generator. These are three different quantities.

### The reversible step

The legacy generator used here is a linear congruential generator. Set `M=2⁴⁸`, `A=25214903917` and `B=11`. Seeding and advancing give

![Equation 8](equations/08.svg)

Each draw advances **before** extracting bits. Since `A` is odd, `gcd(A,M)=1`. The extended Euclidean algorithm gives `A⁻¹=246154705703781 mod M`. Subtract the increment and undo the multiplication.

![Equation 9](equations/09.svg)

The 48-bit mask drops the high 16 bits of the seed. No number of observations from this stream alone can separate two world seeds that differ only there.

### How one state turns into a draw

For `nextFloat()`, the value is `u=hi_24(s)/2²⁴`. For `nextInt(n)`, let `r=hi_31(s)`. On an accepted draw,

![Equation 10](equations/10.svg)

For other bounds, Java rejects `r≥2³¹-(2³¹ mod n)` and draws again. Under the model of independent uniform 31-bit draws, this removes modulo bias. A deterministic generator with `2⁴⁸` equally likely starting states cannot divide those states equally among five outcomes because `5∤2⁴⁸`. For `n=5`, three of `2³¹` inputs are rejected. [`Packs`](../src/main/java/stillwater/Packs.java) simulates this loop. For a known bound the inverse search rejects a schedule if the proposed draw would have been discarded. It does not insert extra calls to recover the shifted schedule. The fallback without a biome table cannot check unknown species or size bounds.

The starting X and Z each use `J_16(s)=hi_4(s)`. The generated angle is `360u` degrees. In exact arithmetic its byte is

![Equation 11](equations/11.svg)

The solver checks the Java float calculation again in `packed`. The companion program tests all `2²⁴` float inputs. For this implementation the count of different bins is zero.

### Biome, species and group size

Stillwater reads the biome at the chunk's minimum X and Z at maximum build Y. [`Tables`](../src/main/java/stillwater/Tables.java) gives its creature probability `p`, ordered weights `a_j` and inclusive size intervals `[l_j,h_j]`.

A group starts when `u<p`. For the usual `p=0.1` stored as a Java float, the test is `hi_24(s)<1677722`. For the next draw set `T=∑_j a_j`. Row `j` wins when

![Equation 12](equations/12.svg)

A fixed size consumes no draw. A variable size consumes one and gives `l_j+J_(h_j-l_j+1)(s)`. This distinction changes the position of every later state.

In a bamboo jungle, the ordered weights are `12,10,10,8,10,40,80`. Keep the two chicken entries separate. Their positions in the table matter. The total is 170. Pandas occupy `[90,170)` and their count is 1 or 2. Sheep occupy `[0,12)` with a fixed count of 4. Without a known table the inverse search uses the default probability and tries both count schedules.

### Movement within a group

After **every** successful member, including the last, four calls to `nextInt(5)` move the attempted position.

![Equation 13](equations/13.svg)

If either coordinate leaves the chunk, the generator discards **both** attempted coordinates. It redraws both axes from the first position of the current group, even after the last animal in that group. Write `r` for the number of failed movements before a movement lands inside the chunk. Each attempt costs four draws, and the next yaw costs one.

![Equation 14](equations/14.svg)

Between groups, the movement is followed by a group test, a species draw, a size draw only when the new group has a variable size, two coordinates and the next yaw. Put `v=[l_j≠h_j]` for the **new** group. Assuming successful placements and no rejected bounded draws,

![Equation 15](equations/15.svg)

| Boundary redraws | Same group | Next group, fixed size | Next group, variable size |
| ---: | ---: | ---: | ---: |
| 0 | 5 | 9 | 10 |
| 1 | 9 | 13 | 14 |
| 2 | 13 | 17 | 18 |
| 3 | 17 | 21 | 22 |

The formulas allow any nonnegative redraw count. The table shows only the first four. A nine-draw gap can describe a within-group redraw or a new fixed-size group. The resulting position and the species test distinguish them.

**What the solver tries.** A pair, triple or quartet gets at most one redraw in total. For two members followed by a different species, Stillwater tries zero or one redraw between the first two animals and zero through three after the second. With two size schedules that gives `2·4·2=16` schedules for a fixed order. The clean cases run first. The solver skips redraws when no possible starting coordinate for that movement is close enough to an edge.

Inside `Inference`, a nonnegative gap code is a redraw count within a group. A negative code stores the negative of the full distance to a new group's yaw. For a boundary distance `g`, recover `r=⌊(g-9)/4⌋` and `v=(g-9) mod 4`. Only 0 and 1 are valid for `v`. Replay checks that every movement before the last leaves the chunk, that the last stays inside, and that the next group passes its own draw tests. Failed placements are outside this model.

### The twenty draws in the example

These are the states on the winning path, reconstructed after solving. The inverse search initially knows only the observations and possible schedules.

| Draw | Meaning | Result |
| ---: | --- | --- |
| 1 | First group test | 0.0224004&lt;0.1 |
| 2 | Species | 120 in [90,170), panda |
| 3 | Count | 1+1=2 |
| 4, 5 | Local X, Z | (2,9) |
| 6 | First yaw | 113 |
| 7–10 | Movement | (4-2,4-0)=(2,4) |
| 11 | Second yaw at (4,13) | 120 |
| 12–15 | Movement after last panda | (1-2,2-2)=(-1,0) |
| 16 | Second group test | 0.0157797&lt;0.1 |
| 17 | Species | 7 in [0,12), sheep. No size draw |
| 18, 19 | New local X, Z | (3,15) |
| 20 | First sheep yaw | 136 |

## 3. Count the information

There are two useful questions. How surprising is an observation under a simple model? How many possibilities does the implemented search actually leave?

For an event with probability `p`, its information is `-log_2 p` bits. For a distribution, the mean is `H=-∑_i p_i log_2 p_i`. To measure the reduction from `N_0` equally weighted candidates to `N_1` survivors, use

![Equation 16](equations/16.svg)

The last expression describes a particular filter. It need not equal the average entropy. If observations depend on one another, add **conditional** information, using `P(A,B)=P(A)P(B∣A)`.

### Why some pairs are better

For independent uniform `U,V∈{0,1,2,3,4}` there are 25 ordered pairs. Exactly `5-|d|` have `U-V=d` for `-4≤d≤4`.

![Equation 17](equations/17.svg)

A zero displacement gives `log_2 5≈2.32` bits on one axis. A particular signed displacement of four gives `log_2 25≈4.64`. The two-dimensional step `(4,4)` is 25 times less likely than `(0,0)`, a difference of `log_2 25` bits.

The observed panda step `(2,4)` has model probability `(3/25)(1/25)=3/625`. That is about 7.70 bits. For one order, the first position gives eight nominal bits and the two yaw bytes give sixteen. A rough count of surviving starting states is

![Equation 18](equations/18.svg)

Try two orders and include the probability of starting the group, drawing a panda and getting two members.

![Equation 19](equations/19.svg)

Enumerating the clean schedule in both orders leaves **3,733 distinct decoration values**. The difference is expected. The estimate treats draws as independent and ignores boundary effects, float discretization and overlap between hypotheses. The observed reduction in the decoration domain is `48-log_2(3733)≈36.13` bits.

The companion program separately enumerates both orders for one redraw. It unions the decoration values before counting, so paths reaching the same value would count only once.

| Panda pair schedule | Distinct decoration values | Reduction from 2⁴⁸ values |
| --- | ---: | ---: |
| Clean movement | 3,733 | 36.13 bits |
| Exactly one redraw | 407 | 39.33 bits |
| Either of those paths | 4,140 | 35.98 bits |

The last row is the appropriate count when the redraw history is unknown and these two schedules are allowed. The first two rows are disjoint in this example. Their information reductions cannot be added.

Three clean members give a useful planning estimate of `8+3·8+4H(Δ)≈44` bits before spawn tests and ordering ambiguity. Four give about 58 nominal bits, but this stream only has 48. A fourth member can help reject wrong schedules. It cannot reveal any of the missing upper world-seed bits.

## 4. Recover the generator state with a lattice

The hard part is finding the starting state without iterating through `2⁴⁸` possibilities. Each position or yaw gives an interval for a different state. A lattice lets us search those intervals together.

### Write every draw in terms of one unknown

Let `s` be the state **after** drawing the first X. Write `F^t(s)=[a_t s+b_t]_48`. Repeated substitution gives

![Equation 20](equations/20.svg)

The recurrence avoids dividing by `A-1`, which has no inverse modulo `2⁴⁸`. For the two pandas and the first sheep, the observations are `v=(2,9,113,120,136)` and the offsets from draw 4 are `t=(0,1,2,7,16)`.

| Offset | Multiplier aₜ | Increment bₜ | Observation |
| ---: | ---: | ---: | --- |
| 0 | 1 | 0 | X |
| 1 | 25214903917 | 11 | Z |
| 2 | 205749139540585 | 277363943098 | First panda yaw |
| 7 | 61282721086213 | 25979478236433 | Second panda yaw |
| 16 | 120681609298497 | 14307911880080 | First sheep yaw |

For `k` animals the lattice dimension is `n=k+2`. Later coordinates come from differences of bounded draws. Stillwater checks those separately instead of treating them as fresh uniform coordinates.

### Turn truncated outputs into a box

An observed `r_j`-bit prefix `v_j` requires

![Equation 21](equations/21.svg)

X and Z have `r_j=4` and yaw has `r_j=8`. Multiply each dimension by `f_j=2^(r_j-4)`. The position scales stay at 1 and the yaw scales become 16. All intervals now have width `L=2⁴⁴`.

Remove the modular reduction by introducing integers `k_j`. Move the constant part to the center of the target interval.

![Equation 22](equations/22.svg)

The sign of `k_j` is free. The first coordinate is the original state, so we can take `k_0=0` and let `s` range over integers. Reducing the first coordinate modulo `M` at the end recovers the 48-bit state.

### Build the row basis

For this five-dimensional example, integer combinations of the following rows generate the possible vectors `z`.

![Equation 23](equations/23.svg)

The first coefficient is `s` in this original basis. Every other row adjusts one coordinate by a whole scaled modulus. As a check, the determinant is `M^(n-1)16^k`. Dividing the box volume by the lattice cell volume gives the expected number of points for a randomly translated box.

![Equation 24](equations/24.svg)

For two, three and four animals that gives `2²⁴,2¹⁶,2⁸` points respectively, before checking movement or biome rules. This independently recovers the initial position and yaw bit count.

### Shorten the basis without changing the lattice

The original rows are long and nearly aligned. [`Lattice.reduce`](../src/main/java/stillwater/Inference.java) uses Lenstra–Lenstra–Lovász reduction (LLL). For the current rows `b_i`, Gram–Schmidt gives orthogonal directions `b_i^*`, coefficients `μ_ij` and squared lengths `N_i`.

![Equation 25](equations/25.svg)

For `j=i-1,…,0`, replace `b_i` by `b_i-round(μ_ij)b_j`. Then test the Lovász condition with `δ=0.95`.

![Equation 26](equations/26.svg)

If it fails, swap the two rows and reconsider the preceding pair. Integer row subtraction and swaps are reversible over the integers. They preserve the lattice and the magnitude of its determinant. The transformed coefficients no longer have to equal the original seed. We recover it from the first coordinate of the **point**.

### Enumerate the integer box

Earlier versions searched a sphere with a small floating-point margin. That margin was never a bound on rounding error. Since 0.5.1, Stillwater keeps floating point for **choosing basis operations** and uses integers for **deciding which points to visit**.

Use `B` for the current row basis and `q` for an integer row of coefficients, so `z=qB`. For each coordinate, convert the half-open observation interval into inclusive integer endpoints.

![Equation 27](equations/27.svg)

A candidate fits the box exactly when `ℓ_j≤z_j≤u_j` for every `j`. For example, local X equal to 2 requires `2L≤s≤3L-1`. Excluding the upper endpoint prevents neighboring bins from overlapping.

#### Keep an integer inverse

Take `S=16M=2⁵²` and store `D=SB⁻¹`. These letters are local to this derivation. The decoration value from section 2 is unrelated to this matrix. For the original triangular basis, solve `z=qB` directly.

![Equation 28](equations/28.svg)

Since each scale is 1 or 16, multiplying by `S` clears every denominator. Initially `D_00=S`. For `i>0` the only nonzero entries in column `i` are `D_0i=-16a_(t_i)` and `D_ii=16/f_i`.

Subtracting `m` times basis row `j` from row `k` changes the coordinates of the same point by `q'_j=q_j+m q_k`. Add `m` times column `k` of `D` to column `j`. When swapping two basis rows, swap the corresponding columns of `D`. The invariant is

![Equation 29](equations/29.svg)

The code stores each column of `D` as one row of `dual`. A different floating-point rounding decision in LLL may change the basis and the amount of work. Each completed integer operation preserves the lattice.

#### Project the box onto each coefficient

The minimum of a linear function on a box occurs at a corner. For each term, pick the smaller endpoint product to get the minimum and the larger to get the maximum.

![Equation 30](equations/30.svg)

Every valid coefficient satisfies `m_i≤q_i≤M_i`. `bounds` uses `BigInteger` for these products. Shifting a signed integer right 52 bits computes floor division by `S`. Negating before and after the shift computes ceiling division. If any interval is empty, the box is empty of lattice points.

#### Tighten the bounds during recursion

Choose coefficients from last to first. Suppose indices above `i` are fixed. Their contribution to coordinate `j` is `p_j=∑_(k>i)q_k B_kj`. Bound the contribution of the rows below `i` by

![Equation 31](equations/31.svg)

The current coefficient has to satisfy

![Equation 32](equations/32.svg)

Call the left and right sides `l` and `h`, and set `d=B_ij`. Intersect the current coefficient range with the following interval for each coordinate.

![Equation 33](equations/33.svg)

When `d=0` the branch survives only if `l≤0≤h`. At row zero no unresolved contributions remain. Every surviving point is inside the box. Its first coordinate gives the X state. Forward replay still has to check the movement, group and biome conditions.

The bounds can be loose before the last row, but they contain every possible contribution. This is an integer argument for a fixed schedule. Checked long arithmetic raises an error on overflow in the basis updates and interval products. The argument assumes reduction terminates and the calculation completes. It gives no guarantee that the true schedule was included or the animal observations were unchanged.

### Walk backward to the decoration value

The winning state for X is `s_4=50374301076834`. Let `v` be 1 for a variable count and 0 for a fixed count. The group test occurred `2+v` steps before X. Undo those steps, then undo the group test itself and the initial XOR.

![Equation 34](equations/34.svg)

Here `v=1`, `s_gate=6305163839409`, `s_0=90334375138942` and **`D=90354346602515`**. A same-group hypothesis needs at least the observed number of members. The mixed-group path requires exactly two members in the first group when the biome is known.

## 5. Reverse the chunk decoration formula

### Where the world seed enters

Chunk coordinates are multiplied by 16 before seeding. Use block origins `X,Z`, including their signs. Start another legacy stream with `r_0=w⊕A` and `r_i=F(r_(i-1))`. A Java `nextLong()` combines two 32-bit outputs by **signed addition**. Define

![Equation 35](equations/35.svg)

When the second output is negative, the addition borrows one from the upper half. Concatenating unsigned words would miss that borrow. The first word's sign is immaterial after reduction modulo `2⁶⁴`.

![Equation 36](equations/36.svg)

For the recovered world seed, the signed multipliers are `-7269508710452311861` and `-8170164994821659005`. Both are odd. Substitution with `X=Z=32` gives the decoration value from section 4.

### The first bits are free

Let `ν_2(x)` count the trailing zero bits of `x`, with `ν_2(0)=∞`. Put `v=min(16,ν_2(X),ν_2(Z))`. Since `a=1+2u` and `b=1+2t` for integers `u,t`,

![Equation 37](equations/37.svg)

XOR the known low bits out of `D` to obtain

![Equation 38](equations/38.svg)

At `(32,32)`, `v=5`. The low six bits of `w` must equal 19. To start with 17 known bits we try `19+64j` for `0≤j<2048`. The solver starts at 17 because `nextLong()` discards 16 state bits and forcing odd changes bit zero.

### Why some origins save another bit

Suppose two proposed seeds agree on their lowest `n≥17` bits. Their internal states agree modulo `2^n` after every step. Right-shifting by 16 therefore fixes `n-16` bits of each multiplier. Multiplying by the origins fixes at least `n-16+v` bits of their sum.

There is one more cancellation. For two seeds that first differ at bit `n`, the starting XOR preserves this difference modulo `2^(n+1)`. Multiplication by odd `A` preserves it too, since `A2^n≡2^n mod 2^(n+1)`. Both multiplier differences are therefore `2^(n-16)` modulo `2^(n-15)`. Forcing the lowest bit to 1 leaves that difference intact. Thus

![Equation 39](equations/39.svg)

If `X+Z` is divisible by `2^(v+1)`, the right side vanishes. This happens when both origins have the same finite trailing-zero count below the cap. Seeds agreeing on still more bits satisfy the same bound. The outer XOR with `w` limits the guarantee to `n` bits.

![Equation 40](equations/40.svg)

For each prefix `p` of length `n`, discard it if `[D(p)⊕D]_(n-ℓ)≠0`. Otherwise try `p` and `p+2^n` at length `n+1`. At 48 bits require full equality. This is the recursion in `start` and `liftFast`.

| Block origin | v | Delay ℓ | 2 to the power ℓ |
| --- | ---: | ---: | ---: |
| (16,32) | 4 | 12 | 4,096 |
| (16,16) | 4 | 11 | 2,048 |
| (32,32) | 5 | 10 | 1,024 |
| (64,64) | 6 | 9 | 512 |
| (0,0) | 16 | 0 | 1 |

The last column is a cost estimate for unresolved bits. It is not a bound on the number of roots or a timing guarantee. At the origin, `D(w)=w` exactly.

### A real collision

Both lower words found in the example satisfy

![Equation 41](equations/41.svg)

Every later draw from that same decoration stream agrees for these two seeds. Even an unlimited number of perfect observations from this stream cannot separate them. Another chunk has different multipliers in the sum, and bedrock uses a separate generator.

### Search order and cross-checks

For a pair, the solver orders work by

![Equation 42](equations/42.svg)

The first factor estimates the number of matching displacement draws. The second estimates lifting work. For the panda pair the score is `3·1·1024=3072`. Lower scores run first. With ambiguous edge masks this uses representative coordinates and caps distances at four. Impossible unambiguous jumps are excluded.

The solver first tries two consecutive species in one chunk, then groups of four and three, first without and then with a boundary redraw. It tries up to 24 subsets per group size and pass, pruning impossible movement orders. The pair fallback considers groups containing exactly two eligible members and checks both clean and one-redraw movements. Its two hypotheses use the same positions and angles, so the displacement probability in section 3 only estimates the clean part of the work.

For each lower word, `witness` predicts the first animal of another chunk under the fixed and variable count schedules. The score is 2 for matching X, Z and yaw, 1 for position alone and 0 otherwise. One uniform position match has nominal probability `1/256` for a fixed schedule. Including yaw gives `1/65536`. Searching many animals and both schedules increases the chance of accidental matches. The witness test uses the default group threshold and does not check the species draw. It is a priority rule, not final verification.

## 6. Find the upper 16 bits

Every lower word `w` has the following extensions.

![Equation 43](equations/43.svg)

Interpret the result with `signed_64` for chat. The general search tries every `h` for each eligible lower word. Before doing that, Stillwater checks two cheap possibilities.

### A seed produced by Java's random seed picker

A blank seed field in the vanilla path examined here calls `RandomSource.create().nextLong()`. The result is a 64-bit number produced from a 48-bit state. This restriction is known in [prior seed-reversal work](https://github.com/mrdarrengriffin/seedcraft/issues/5). It lets us replace a 65,536-way search with a lookup when that generator was used.

Call the first state `u` and the second `v=F(u)`. Let `P=hi_32(u)` and `y=signed_32(hi_32(v))`. Then `W=[2³²P+y]_64`. From `w` alone we know

![Equation 44](equations/44.svg)

Subtracting signed `y` repairs any borrow. For example, if the low word ends in `ffffffff`, `y=-1` and the numerator is `w+1`.

Write `u=2¹⁶P+i`, where `0≤i<65536`. Substitute into the generator step, divide by `2¹⁶` and keep the low 16 bits.

![Equation 45](equations/45.svg)

Precompute all `T(i)` once. The last line gives the bucket to read. For every `i` in that bucket, the bottom 16 bits of `v` are `[Ai+11]_16`, and the other 32 bits are already known. Rebuild both states and the full output.

![Equation 46](equations/46.svg)

| Number of entries in a bucket | Number of buckets | First-state suffixes represented |
| ---: | ---: | ---: |
| 0 | 7,441 | 0 |
| 1 | 50,654 | 50,654 |
| 2 | 7,441 | 14,882 |

### Why the lookup counts distinct outputs

Two distinct first states producing the same full output would have identical upper 32 bits. To see this, recover `y` from the low 32 bits of the output and subtract it to recover the first high word. The first states could therefore differ only by a suffix difference `d` with `1≤|d|≤65535`. Equal second high words would also require the two second states to be within 65,535 of one another.

Their difference modulo `M` is `Ad`. Enumerating the 65,535 positive differences suffices by symmetry. For `r_d=(Ad) mod M`, the [companion program](Trace.java) finds

![Equation 47](equations/47.svg)

So no two first states produce the same full output. This argument concerns the Java seed picker. It does not prevent the decoration collision in section 5.

### Entropy before and after observing the lower word

Assume a uniformly distributed 48-bit first state. Write `W` for the random full output and `L=[W]_48` for its random lower word. Let `w` be one observed value of `L`. Every suffix in its lookup bucket reconstructs exactly one valid first state. By injectivity, those states give different full seeds and are equally likely given `L=w`.

![Equation 48](equations/48.svg)

An empty bucket has probability zero under this model. It has no conditional entropy value to assign. A manually chosen seed can still have those lower bits.

For the average, weight each bucket by the number of suffixes it contains. The 7,441 double buckets account for 14,882 of the 65,536 possible suffixes. The suffix is uniform even though the bucket index is not.

![Equation 49](equations/49.svg)

The average describes the seed picker before seeing a particular lower word. For one observed word, read its bucket size instead.

### A signed 48-bit number

Sign extension tries one candidate per `w`.

![Equation 50](equations/50.svg)

This quickly covers ordinary small positive and negative inputs. It finds `8123210195` in the example. The method label in chat says which branch found the match. It cannot tell us whether someone typed the seed.

### When the full search runs

Mixed groups, triples and quartets fall back to all upper words if the shortcuts fail. For pairs, each worker takes 32 decoration values at a time. It tries the shortcuts for all resulting lower words, then all upper words for the score-2 candidates. Score-1 candidates follow after the workers finish. Score-0 candidates get a full search only if the pair had a known biome table. The number of workers is `max(1,min(6,available processors-1))`.

A displayed candidate count can refer to a single batch. It is not necessarily the total number of lower words across all orders and groups. The mod returns on the first complete bedrock match.

## 7. Predict bedrock

The bedrock floor uses a separate positional generator that depends on **all 64 bits**. This section follows `Cell.hash`, `mix` and `FloorKey` in [`Inference.java`](../src/main/java/stillwater/Inference.java). It explains the constants needed to reproduce the test without running the world generator.

All additions, left shifts and products in this section wrap to 64 bits unless marked otherwise. Let `R_j(x)=⌊[x]_64/2^j⌋` be a logical right shift. A left rotation is

![Equation 51](equations/51.svg)

### Expand the seed

Use these unsigned hexadecimal constants.

| Symbol | Hex value |
| --- | --- |
| S | `6a09e667f3bcc909` |
| G | `9e3779b97f4a7c15` |
| P | `bf58476d1ce4e5b9` |
| Q | `94d049bb133111eb` |
| K₀ | `bbf7928b7bf1d285` |
| K₁ | `c4dc7cf90e1b3b94` |

`K_0,K_1` are the two big-endian halves of the MD5 digest of the UTF-8 bytes of `minecraft:bedrock_floor`. The digest selects the named random stream. It is constant across worlds.

The mixing function scrambles a 64-bit input by alternating XOR shifts and multiplication.

![Equation 52](equations/52.svg)

Set `u=W⊕S`. The initial pair is `(l,h)=(m(u),m([u+G]_64))`.

### Take two xoroshiro128++ outputs

For state `(a,b)` the first output is

![Equation 53](equations/53.svg)

Set `t=a⊕b`. The next state and the pair of consecutive outputs are

![Equation 54](equations/54.svg)

`second` computes the second **output**, not the second state word. Define `Z(0,0)=(G,S)` and `Z(a,b)=(a,b)` otherwise. The fallback avoids xoroshiro's all-zero state. To obtain the two bedrock key words `k_0,k_1`, take two outputs, XOR the name digest, then take two outputs again.

![Equation 55](equations/55.svg)

Here `U` applied to a pair uses its two components as arguments. The example gives `b8d68e4eca21e223` and `1232d80e6095525b`.

### Hash a block position

For block `(x,y,z)`, the first multiplication in Java is **32-bit** because both operands are `int`. Sign-extend its wrapped result before XOR with the other 64-bit terms. The final shift is arithmetic, so negative numbers round down.

![Equation 56](equations/56.svg)

The positional draw is

![Equation 57](equations/57.svg)

This leaves a 24-bit integer. At `(1,-63,0)` the example hash is `0000792941c39d60`, and `r=5751504`.

### Apply the vertical gradient

Put `j=-59-y`. The floor rule compares `r/2²⁴` to `j/5`. Multiplying through gives the exact integer test used by the mod.

![Equation 58](equations/58.svg)

For the example cell, `5·5751504=28757520<67108864=4·2²⁴`. The observed block is bedrock. The other lower word with high bits all zero fails here. Its other high-bit choices still have to be considered to establish uniqueness.

| Y | Nominal bedrock probability | Rarer outcome | Mean bits for one isolated observation |
| ---: | ---: | --- | ---: |
| −63 | 4/5 | Other | 0.722 |
| −62 | 3/5 | Other | 0.971 |
| −61 | 2/5 | Bedrock | 0.971 |
| −60 | 1/5 | Bedrock | 0.722 |

The exact marginal under a uniform 24-bit draw is `p_j=⌈j2²⁴/5⌉/2²⁴`. The table rounds the binary entropy `-p_j log_2 p_j-(1-p_j) log_2(1-p_j)`. At the entirely solid or empty endpoints the outcome is fixed and its entropy is zero.

### Why test rare outcomes first?

For a wrong candidate, let `q_i` be the chance of agreeing with observed block `i`. Testing `i` before `j` costs an expected `1+q_i` comparisons for that pair. Reversing them costs `1+q_j`. Trying the rarer observed outcome first usually rejects more candidates early.

Stillwater sorts by `j` for observed bedrock and `5-j=y+64` for other blocks. This approximates sorting by increasing `q_i`. Under independence the expected checks for `N` cells would be

![Equation 59](equations/59.svg)

The empty product is 1. This expression is only a cost model. Real cells share a key, and the survivors of earlier tests can be highly correlated. For a finite candidate set the exact information gained at step `i` is `log_2(N_(i-1)/N_i)`, where `N_i` counts survivors.

An earlier experiment instead chose the cell that split the remaining candidates closest to half. If a fraction `p` predicts bedrock, the mean remaining fraction is `p²+(1-p)²=2(p-1/2)²+1/2`. This is smallest at `p=1/2`. That approach minimizes expected survivors per observation, but choosing the next cell requires evaluating many predictions. Stillwater already has the blocks, so it uses the cheaper fixed order.

## 8. Check the calculation

The clean mixed-group search returns the same two lower words as the union of all 16 supported schedules per ordering. Two lower words times 65,536 upper words give `131072=2¹⁷` candidates. [`Trace.java`](Trace.java) tests every one against the [floor snapshot](../src/test/data/8123210195.floor) in **file order** so the count at each step is reproducible. The normal mod uses the sorted order described above and exits earlier.

| Blocks checked in file order | Surviving full seeds |
| ---: | ---: |
| 0 | 131,072 |
| 1 | 104,767 |
| 2 | 83,428 |
| 5 | 11,908 |
| 6 | 11,908 |
| 10 | 1,100 |
| 12 | 83 |
| 16 | 83 |
| 32 | 28 |
| 193 | At least 2 |
| 194 | 1 |
| 9,216 | 1 |

The sixth block eliminated no candidates. Neither did blocks 13 through 16. Counting every observed block as another independent bit would give a very misleading answer.

The only full seed in this set that matched all `9·16²·4=9216` observations was **8123210195**. This establishes uniqueness among the extensions of the two lower words recovered for the tested schedules. It is not a proof over all possible worlds or all possible placement failures.

### Run it locally

From the repository root with JDK 25 and Python 3.10 or newer, run the following in a Unix shell.

```sh
python3 build.py --test
javac -cp build/Stillwater-0.6.0.jar -d build/trace docs/Trace.java
java -cp build/Stillwater-0.6.0.jar:build/trace stillwater.Trace
```

On Windows use `py -3` for Python and quote the final classpath as `"build/Stillwater-0.6.0.jar;build/trace"`.

The test build runs this trace automatically. The last two commands rerun it on its own. The program reads the saved positions, yaw bytes and block observations. It uses the known bamboo jungle biome for this chunk. The expected seed is checked at the end. The printed draw table shows multiple ways to interpret each state. Only the column corresponding to the actual call for that row is consumed. The trace also checks the count at each listed early checkpoint, the first unique prefix, the lookup histogram, the minimum state separation and every possible yaw input. [RedrawTest.java](../src/test/java/stillwater/RedrawTest.java) uses `java.util.Random` to generate examples of all 16 schedules and checks that the solver recovers their states and rejects the wrong redraw count.
