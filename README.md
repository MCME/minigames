# MiniGames

MiniGames runs staff-hosted games on the Paper servers of Minecraft Middle-earth (MCME). Guides create and manage
the games, and players join them or just spectate. A game is either public, announced on every server and on
Discord, or private, for invited players only.

MiniGames 3.0 runs on Paper 26.2 with Java 25. Players answer quiz questions and GeoGuessr guesses in Paper dialogs,
and staff use dialogs for question forms and confirmations. See [CHANGELOG.md](CHANGELOG.md) for what changed.

## Games

- **Lore Quiz:** the host prepares questions and sends them one by one to the players, who answer in a dialog.
  Questions come from the shared question table or from saved quiz files, and players can submit new ones for staff
  to review. There are four types: single choice, multiple choice (more than one answer may be correct), free answer
  (it must match the correct answer) and number (it must be within a range of the correct number).
- **Race:** the host sets a start, a finish and a series of checkpoints, each marked in the world with a marker
  design. Racers are caged at the start, freed after a countdown, and have to pass the checkpoints in order, with a
  compass pointing to the next one. The scoreboard shows the rankings, and race records and personal bests are kept.
  Races and markers can be saved to file and loaded again.
- **Hide and Seek:** one player, picked at random or by the host, is the seeker. The seeker is caged and has to look
  down while the others hide inside a radius, then has to find them by moving next to them. Hiders are hidden on
  Dynmap. The scoreboard shows the times and how many players are still hidden.
- **GeoGuessr:** players are teleported near a random public warp in the game's world and guess its name. The text of
  nearby signs is hidden during a round, so it doesn't give the place away. Areas limit where the warps may be, and a
  blacklist leaves warps out.
- **Manhunt:** a version of Hide and Seek with several seekers, called hunters, who catch the others by walking into
  them or right-clicking them. Hiders get speed and jump boosts. Hunters get a fire charge that gives them a double
  jump every 15 seconds.
- **Werewolf:** a social deduction game. The host picks the roles, from about a hundred configurable ones, on a role
  screen. Each player gets their role as a book, and the village votes players out.

Winners are announced with titles, and wins go into the high scores (`/game leaderboard`).

## Commands

`/game help` lists every subcommand by group, and `/game help <subcommand>` explains one. `/game` is for players
only.

- **Playing:** `/game check` lists the running games. Then `/game join <game>`, `/game leave`,
  `/game spectate <game>` (`/game spectate !off` stops), `/game info [game]`, `/game stats` and
  `/game leaderboard <type>`.
- **Hosting:** `/game create <quiz|race|hide|geo|manhunt|werewolf> <name> [private]`. A Quiz, Race or GeoGuessr game
  is announced with `/game ready` once it's set up; the other three are announced when they're created. A private
  game is never announced, and only players invited with `/game invite <player>` can join it. `/game end` ends your
  game.
- **Rounds** start with `/game send` (Quiz), `/game start` (Race and Werewolf), `/game hide` (Hide and Seek),
  `/game hunt` (Manhunt) and `/game round` (GeoGuessr). `/game timer <seconds>` sets a countdown before them.
- **Switches** such as flight, teleport, private and collision are set with `/game allow` and `/game deny`, or on the
  screen that `/game switchables` opens.
- **Game chat:** `/gc <message>` reaches the players, spectators and manager of your game. `/gc !off` and `/gc !on`
  switch it off and on for you. From the console, `/gc` reaches every running game.

## Permissions

| Node | Gives |
|---|---|
| `minigames.user` | Playing: joining, leaving, spectating, `/gc`, help, stats, and submitting quiz questions. |
| `minigames.manager` | Hosting and managing games. |
| `minigames.staff` | `/game delete`, `acceptquestions`, `reviewquestions`, `resetscores` and `restoresigns`. |

All three default to op. They don't include each other, so a host usually needs `minigames.user` too, for `/gc`,
help and joining. `minigames.*` is declared without child nodes, so it only works through a permission plugin that
expands wildcards.

## Requirements

- Paper 26.2 and Java 25.
- PluginUtils 2.0.6 (required).
- Optional plugins. MiniGames enables without any of them:
  - Guidebook 2.0.1 or newer: its welcomes are hidden while a GeoGuessr game runs, because they would name the place.
  - DiscordSRV: the "new game" post on Discord, in the channel set by `discord.channel` (default `Global`).
  - MCME-Connect: announcements reach every server on the network.
  - MCME-Warps-Paper: GeoGuessr's warps, read from `plugins/MCME-Warps-Paper/warps` (set by
    `geoguessr.warps-folder`).
  - Multiverse-Core: its worlds are loaded before leftover race markers are put back.
  - Dynmap: players are hidden on the map in the games that do that.
- Players need a Minecraft client that can show dialogs: 1.21.6 or newer.

## Building

You need JDK 25 and Maven.

```sh
mvn -B package
```

This runs the tests and builds `target/MiniGames-3.0.0.jar`. The dependencies come from the public Maven repositories
of PaperMC, MCME and DiscordSRV, so no login is needed.

## Data

Everything lives in `plugins/MiniGames/`:

| Path | What it holds |
|---|---|
| `config.yml` | The Discord channel, emoji and tag, and GeoGuessr's warp folder. |
| `QuizQuestions/questionTable.dat`, `questionCategories.dat` | The shared question table and its categories. |
| `QuizQuestions/*.json` | Saved quizzes, `submitted.json` with the submitted questions, and the `r<date>.json` files that `/game reviewquestions` makes from it. |
| `Races/*.json` | Saved races. |
| `Races/markerData/*.mkr` | Marker designs. |
| `Races/restoreData/` | What the markers cover while a race runs. A file that can't be restored moves to `unreadable/`. |
| `Highscore/highscore.yml`, `racetime.yml` | Wins, and race records and personal bests. |
| `GeoGuessr/areas.yml`, `blacklist.yml` | GeoGuessr's areas, and the warps it leaves out. |
| `GeoGuessrRestore/restoreGeo.yml` | Sign text a GeoGuessr round has hidden, kept until the round puts it back. |
| `Werewolf/werewolfConfig.yml` | The Werewolf roles. |

`config.yml` is written only when it's missing. Files are rewritten whole, through a temporary file in the same
folder, and MiniGames never replaces a folder, so `Races/markerData` can be a link shared by several servers.
