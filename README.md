# GenMap

GenPvP: the base map of every week made in place (Pika: "randomly generated from modular sections").
Paper 1.21.11, Java 21, needs GenCore.

- `/genmap learn` reads the template world (`plugins/GenMap/template/`, region files, no world loaded): cube pieces
  of the random cells, ground layer + KOTH + road corridors kept as they are, sunken cubes as groups, how often each
  layer has a cube.
- Weekly reset (GenCore `weekly-reset.mode: auto`): a seed and a palette; sunken groups dug at new places, every
  other cell gets a template piece (turned / mirrored) or a random shell (1..5 faces), colours swapped by the
  palette, written chunk by chunk without blocking (only blocks that differ). No restart.
- `/genmap preview [seed] [palette]` writes into an empty world of its own.

Build: `./gradlew build` (GenCore 0.3.0 from mavenLocal). The test `MainMapTest` runs on `../Main` when the map
folder is there (it is not part of the repo).
