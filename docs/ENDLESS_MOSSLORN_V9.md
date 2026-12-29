# Endless Mosslorn V9

V9 retains the V8 central layout, the 160-block arena exclusion and the original approach islands.
New terrain uses the world seed and signed coordinates. A 512-block region owns islands by
their midpoint. The region index also includes every intersecting chunk of neighbouring islands.

The planner samples jittered main sites, resolves competing proposals by size and unsigned ID,
then packs whole districts, gardens and splinters in bounded windows. A shared main can cross
a window boundary. Other fills leave a one-chunk margin on the positive sides. The 81-chunk
window and 32-chunk region have no common divisor. Placement uses complete 16-block slices.
Gap targets are preferences. Vertical separation can allow overlapping horizontal projections.

## Assets

The original 21 districts stay in their original order. Four satellite gardens reuse natural
materials and floor relief from the supplied Mosslorn v4.0 map. They have new stone undersides
and hanging roots. The importer reads only overworld region r.0.0.mca and whitelists block types.
It never copies player data, entities, commands or saved chunks.

Run these from the repository root only when rebaking the export. The path must point to
the inner map directory containing level.dat and region.

    python tools/mosslorn_gardens.py "<map directory>"
    python tools/mosslorn_columns.py

The compressed index stores 256 low/high byte pairs per asset in modules then gardenModules
order. Each pair is relative to the module low Y. Regenerate the index whenever the final NBT
or manifest order changes. Independent datapack swaps that alter geometry invalidate the index.
The plannedTop API reports the highest authored block, which can be foliage or a roof.
It does not validate safe standing space, inspect player edits or model the altar.

## Verification

    .\gradlew.bat --offline build
    .\gradlew.bat --offline -I src/test/shattered-world.gradle -PshatteredRuntimeDir=build/v9-smoke runShatteredSmoke

Run the second command twice to check persistence. Use a disposable directory.
The optional -PshatteredV8Seam=true check expects a copy of the V8 smoke world with seed
3812402 and its stored marker in chunk (-1072, 1182). It checks the saved edit, the old
east neighbour and newly decorated chunks beyond the old edge.

Older generator records decode to V9. Fully decorated chunks retain their saved blocks.
At a historical boundary, a structure may end abruptly or resume at a different height.
The locator describes V9 plans and can report a mismatch in an already loaded legacy chunk.
No chunk regeneration or dimension reset runs on upgrade.

## Reference measurements

The [V8](mosslorn-v8.png) and [V9](mosslorn-v9.png) plans cover 4096 by 4096 blocks
centred at the origin for seed 3812402. Gold marks central city modules. Green and teal
mark outer modules by marker elevation. Dark cells have no city module. The altar is omitted.
Outside the central square, the occupied fraction was 17.92% in V8 and 52.94% in V9.
From each outer chunk centre to the nearest module chunk rectangle, P95 fell from
161.99 to 46.65 blocks and the maximum from 299.55 to 132.42.

EndlessMosslornTest separately samples four seeds along 16 directions out to the world
boundary. Its 339,216 chunk observations gave 53.90% occupancy and 55.36% on region seams.
At 21,476 points the 95th percentile was 40.79 blocks and the maximum was 105.99.
These are sample results, not world-wide bounds.
