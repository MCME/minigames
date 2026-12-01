# Changelog

All notable changes to MiniGames are recorded here, in the
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) format.

## [3.0.0] — 2026-12-01

MiniGames 3.0.0 brings the plugin to Paper 26.2 and Java 25. The six games keep their commands, permissions and data
files, all player and staff input goes through Paper dialogs, and a long list of bugs is fixed. Read the upgrade notes
at the end before you install it.

### Added
- Paper dialogs for all player and staff input. They replace the old chat conversations:
  - A quiz question opens in a dialog: one button per choice for single choice, toggles and Submit for multiple
    choice, and a text box with Submit for free and number answers.
  - A GeoGuessr guess goes into a text box ("Where are you?").
  - Creating, submitting and editing a quiz question is one form instead of 6 to 10 chat steps. A mistake brings the
    form back with your values and an error line. A Cancel button replaces `!cancel`. Editing opens the form already
    filled in, so `!keep` is gone, and values may now contain those words.
  - The five confirmations (`delete`, `savequiz`, `saverace`, `savemarker` and `acceptquestions`) are Yes/No dialogs
    instead of typing yes or no in chat. They stay valid for 60 seconds, as before, and show their text without
    colours.
- An **[Answer]** or **[Guess]** button in chat reopens the dialog while time remains, for example after Escape, after
  a teleport, or after another dialog opened on top.
- GeoGuessr takes its warps from MCME-Warps-Paper's warp files (#74):
  - Every public warp in the game's world counts. Each server uses its own world's warps.
  - The folder is set by the new config key `geoguessr.warps-folder`. The default is `plugins/MCME-Warps-Paper/warps`,
    relative to the server folder.
  - A guess ignores upper and lower case, accents, apostrophes and extra spaces, so "helms deep" matches
    "Helm's Deep". Hyphens and the spaces between words still count.
  - Blacklist entries are compared with warp names the same way.
- Log lines at startup that tell an operator what is missing: no DiscordSRV, a Discord channel that doesn't exist, a
  Guidebook older than 2.0.1, and other plugins that can see what players type into dialogs. The upgrade notes list
  them all.
- Automated tests and a build on every change. Each release carries the jar and its `.sha256` checksum.

### Changed
- Built for Paper 26.2 and Java 25, instead of the Spigot 1.18 API and Java 8.
- All six games run on one shared core. Each game has its own players, switches, timers, listeners and dialogs, and
  ending a game stops all of them.
- Messages use Adventure text with the same wording and colours, and the `[MiniGames] ` prefix stays. The console now
  shows them in colour too.
- `/game` and `/gc` stay classic plugin commands, with the same subcommands (minus the removed games), arguments,
  messages and permission nodes. EssentialsX still hands `/gc` over to MiniGames. `/game` has a real usage text
  instead of "TBA", and tab completion leaves out the removed subcommands.
- `/game create golf`, `pvp` or `catch` answers "<type> is currently deactivated." `jump` stays an invalid game type.
- `config.yml` is written only where none exists. An existing file is never rewritten.
- Dependencies: WorldGuard, WorldEdit and the database driver are gone. PluginUtils 2.0.6 is required. Guidebook,
  DiscordSRV, MCME-Connect, MCME-Warps-Paper and Multiverse-Core are optional, and MiniGames enables without any of
  them. MiniGames also loads after MysqlInventoryBridge and Dynmap when a server has them.
- Each answer, form and confirmation checks again, when you click, that its game is still running and that you still
  have the permission. "That game has ended. Nothing was saved." is new.
- When a dialog can't be shown, the player is told so: "The question couldn't be shown. Click [Answer] in chat to try
  again.", the same for [Guess], or "The dialog couldn't be shown." A confirmation that can't be shown counts as No.
- While a player has a quiz question or a GeoGuessr guess open, the lines they type in public chat aren't sent.
  They get a private note pointing to the [Answer] or [Guess] button instead, and the line is never taken as an
  answer.
- A player who has one of MiniGames' own forms open (a question form or a confirmation) when a quiz question or a
  GeoGuessr round arrives gets only the [Answer] or [Guess] button in chat, not a dialog on top of the form. This
  replaces the "already in another conversation" refusals.
- Lore Quiz:
  - The time limit is fixed per question. A wrong-format answer no longer buys a fresh 30 seconds: the dialog comes
    back with an error line and your value.
  - Number answers are read as plain decimal whole numbers, so `010` is 10. It used to be read as 8.
  - The private echo of a choice shows the letters you clicked, in upper case ("B", "BC").
  - New input errors: "You did not choose an answer." and "You did not type in an answer."
  - A question form expires after 10 minutes, like the chat steps did. Its buttons then say "This form has expired.
    Nothing was saved." About an hour after that they stop answering at all.
  - A form field holds at most 256 characters, and no field may contain a `;`, which the question table can't store.
    Both are refused with an error line.
  - New form errors: "You did not type in the question.", "You did not type in choice A." (B, C, D), and "That
    question is no longer in the quiz. Nothing was saved." when the question was removed while you edited it.
  - `/game acceptquestions` refuses a quiz that holds a question with a `;` or a line break. It names those questions
    and saves nothing; edit or remove them, then accept again.
  - `/game reviewquestions` says "There was an error. The submitted questions stay in submitted.json." when it can't
    rename the file, and keeps the submissions.
- GeoGuessr:
  - Guidebook welcomes are hidden for the whole game, for the players and the host, not only during rounds. This
    needs Guidebook 2.0.1 or newer.
  - The blacklist always applies. When it leaves fewer usable warps than rounds, the number of rounds shrinks.
    Earlier versions ignored the blacklist then.
  - `/game ready` and `/game restart` read the warp files without holding up the server. `/game ready` says when no
    public warps were found for the world, when none are usable in the area, when the files couldn't be read, or
    that the warps are still being read. The game then stays not ready, and `/game ready` can be tried again.
  - The hint says "Click [Guess] to type your answer.", and a wrong guess points to the [Guess] box.
  - Sign hiding covers every kind of sign, hanging signs included.
  - After a round has put its signs back, `GeoGuessrRestore/restoreGeo.yml` is emptied, so a later
    `/game restoresigns` never writes old text over newer edits. `/game restoresigns` keeps only the signs it couldn't
    restore, and says how many those were.
  - Two GeoGuessr rounds can't use overlapping areas in the same world at the same time: "Another GeoGuessr round is
    using this area. Wait until it has ended."
  - "Round cancelled." is also sent when a player leaves or is kicked, or the game ends.
- Race:
  - Two races can't use the same area at the same time. `raceset` and `loadrace` refuse with "Another race is using
    this area. Wait until it has ended."
  - "You will get your helmet back" goes only to racers who wore a helmet.
  - `/game start` refuses while the start timer is still counting down, with "You already started the race.", as it
    does once the race has started.
- Hide and Seek and Manhunt: only `/game end` decides a running round and records its wins. A server stop, or the
  game ending because its manager went offline, ends the game and its round without a result. The same goes for the
  last open quiz question: no winner is announced or recorded then.
- Manhunt: a round needs at least one online hunter ("There needs to be at least 1 online hunter.") and at least one
  hunted player. `/game hunter <count>` refuses a count that would leave nobody to hunt.
- Werewolf:
  - The role screen refuses to confirm more roles than there are living players, and says how many roles to remove.
  - `/game start` needs roles confirmed for the players who are alive now: "No roles were given yet." or "The living
    players changed since the roles were given." A second start after an elimination needs a new confirm. Role
    books go only to the players the confirm covered.
  - `/game revive` refuses a player who is in another game or manages one, and ends their spectating first.
- The switches screen (`/game switchables`) works for a manager who isn't playing, does nothing once its game has
  ended, and nothing can be dragged into it. Only the game's current manager can change a switch on it: after
  `/game manager`, a screen the former manager still has open does nothing. It keeps its layout.
- `/game manager` refuses a player who plays in another game or manages one: "<player> is already part of a mini
  game." or "<player> is already the manager of an other game."

### Removed
- Golf, PvP, Catch and Jump games, with their subcommands: `catch`, `catcher`, `golfset`, `loadgolf`, `savegolf`,
  `field`, `loadout`, `loadpvp`, `pvpset`, `respawn`, `saveloadout`, `savepvp`, `teamblue` and `teamred`. `/game files`
  no longer takes `golf`, `pvp` or `loadout`, and `/game delete` no longer takes `golf` or `pvp`.
  - Their folders, `Courses/`, `Arenas/` and `Loadouts/`, are no longer created, read or written. Files in them are
    left as they are. Nothing needs to be done; archive the folders if you don't need them any more.
  - No permission node changes, so no permission setup needs to change.
- GeoGuessr's database connection: the `sqlConnection` config block, the MariaDB driver and the fixed world numbers.
  A block left in an existing `config.yml` is ignored. The default config no longer contains database settings.
- Reading race marker files in the old pre-1.13 block format. Earlier versions converted them when they were loaded.
- The "already in another conversation" refusals, typing `yes` or `no` for confirmations, and the chat prompts of the
  question steps.

### Fixed
- Saved data:
  - Saving a quiz, overwriting one, and every question submission now write the file whole. Earlier versions added a
    copy on every save, so such files grew and could stop loading. Every file MiniGames rewrites (quizzes,
    submissions, races, markers, high scores, the question table, and GeoGuessr's blacklist, areas and sign backup) is
    written to a temporary file in the same folder and then moved into place, and keeps its file permissions.
  - A quiz file that holds several stacked copies loads its last copy, with one warning. A submission file loads the
    questions of all its copies.
  - Leftover race restore files no longer stop at the first one that can't be read, which logged the same error on
    every start. Every file is tried. One that can't be restored, or that names a world that doesn't exist, moves to
    `Races/restoreData/unreadable/` with one warning, and the rest carry on. This clean-up waits until the server has
    loaded its worlds, Multiverse worlds included.
  - High scores and race times are kept in one shared copy per server and saved after each change, so two games that
    end close together no longer erase each other's wins.
  - Names typed into commands are checked before they are used as file names, and a name that isn't allowed is
    refused with an error. Game names are checked the same way when a game is created.
  - Accepting questions into a question table whose last line has no line break no longer glues the first new
    question onto that line.
  - A question table holding bytes that aren't valid UTF-8 is never rewritten: an edit that would rewrite it is
    refused, and loading it logs a warning when it stopped early.
  - Race files are written with decimal numbers, as earlier versions expect, and files with whole numbers load too.
  - Trailing spaces in `areas.yml` and `blacklist.yml` no longer keep an entry from matching.
  - `/game savemarker` reports a failed save instead of saying the marker was saved.
- Games no longer leak into each other:
  - Every event goes to the player's own game. Area limits, the teleport, flight and game-mode blocks, quit and
    rejoin handling and race checkpoints now apply in every running game, not only the oldest one, so two races can
    run at once.
  - A player is in at most one game at a time. Create, join, spectate, revive and question review check every game.
  - Each game has its own switches (flight, teleport, private, warp, spectate, save, collision, invisible, signs,
    glow, throwable and points). A new game starts with the values its type had as the first game after a server
    start. Creating a Quiz no longer turns flight on in a running Hide and Seek, and one private game no longer makes
    every later game private.
  - The switches screen and `/game allow` or `/game deny` change a switch the same way. The screen no longer copies
    teleport into spectate, and it now grounds flying players and sets the team's collision, as the commands do.
  - Each game sets its own team's collision when it starts and whenever the switch changes, so racers in
    back-to-back races no longer collide.
  - `/game timer` sets the countdown for your own game only.
  - `/gc` goes to the players, spectators and manager of the sender's game who have game chat on. A player who isn't
    in a game gets "You are not in a game." From the console, `/gc` goes to every running game.
  - `/game unstuck` works per Hide and Seek game, and no longer answers "already waiting" for good after a game ended
    during the wait.
  - A private Hide and Seek, Manhunt or Werewolf game is never announced, on the network or on Discord.
- Players are put back:
  - When a player joins a game, MiniGames notes their game mode, flight, the hotbar slots the game uses, potion
    effects, compass target, and whether they glow, are invisible or are silent. All of it is put back when they
    leave, when the game ends, and when the server stops. A player who is offline at that moment gets it back at their
    next join while the server keeps running.
  - Armour a game takes is given back once, as it was when taken. Armour the game doesn't take is left as it is.
  - This ends the cases where players stayed changed: flight switched off for good, Werewolf's adventure mode, skull
    helmets and role books, Manhunt's leather armour and fire charge, Race's elytra and compass, and spectators
    switched to survival.
  - Items a game hands out are taken back wherever the player put them.
  - Putting a player back never destroys their own items. What they wear where an item of theirs goes back, or hold
    in a slot the game uses, and isn't the game's moves into their inventory, or drops at their feet when the
    inventory is full.
  - Race gives back the helmet it took at the start without overwriting what the racer wears now, and a second start
    never loses it. A racer who is away when the race ends gets it at their next join. A worn elytra comes back even
    when the inventory is full.
  - Race removes the start cage for a racer who leaves or is kicked during the countdown.
  - Leaving Manhunt no longer takes off the leaver's own armour. A hunter's own item in slot 2 comes back, and a
    player who logs off during a game gets their own items back before they go.
  - Players hidden on Dynmap by Hide and Seek, Manhunt, GeoGuessr or Werewolf are shown again when they leave, are
    kicked, or the game ends. One who is offline then is shown at their next join.
  - No game changes player names any more, so nicknames and prefixes from other plugins stay as they are.
  - Stopping the server ends every running game, puts the players back, and restores race markers and GeoGuessr
    signs. A round still on then ends without a result.
- Games and timers:
  - A game's listeners and timers stop when it ends. An ended race no longer restores its markers again later (the
    repeated "RestoreFile is missing." errors), and an ended GeoGuessr game no longer writes old sign text over later
    edits.
  - The start countdown stops at 0 and its timer is cancelled, so a later start no longer fires at once. A negative
    `/game timer` counts as 0.
  - Ending a game or a round closes MiniGames' open dialogs for it and stops their timers. This covers quiz questions
    and GeoGuessr guesses.
  - Games track players by UUID, so after a player logs out and back in, the game's rules apply to the player who
    rejoined.
  - MiniGames recognises its own inventory screens reliably, such as the switches screen and Werewolf's role screen.
    Clicks in a player's own inventory never act as screen buttons.
- Commands:
  - `/game help <subcommand>` works for every subcommand.
  - Commands also work with the full label `/minigames:game`.
  - Two staff members confirming saves or deletes at the same time each act on their own file.
  - About ten subcommands that failed with an internal error on bad or missing input now answer with a usage or
    error message. Among them: `/game round` without arguments, `setrounds` with a word, `kick` and `ban` with an
    unknown name, `warp` to a GeoGuessr game or a race point that isn't set ("This game has no warp location yet.",
    "This race has no start point yet."), `tpstart` without a start, `question edit` or `remove` past the last
    question, `eliminate` or `vote` on an offline player ("That player is not online."), `restoresigns` when a block
    is no longer a sign, and tab completion of `roleinfo` outside Werewolf.
  - `/gc !on` turns game chat back on however often `/gc !off` was used.
  - `/game files` shows nothing instead of "null" for a file without a description, no longer fails when its folder
    is missing, and its page links are clean commands.
  - `/game loadrace` with an unknown name answers "File not found." without logging an error.
- Lore Quiz:
  - `/game clear` on the last question announces the winner and records the win once.
- Race:
  - A second race running at the same time registers its checkpoints.
- Hide and Seek:
  - A hider who quits counts as found, and the last hider quitting ends the round, as intended. This used to fail
    with an error.
  - A random seeker is picked among the online players. This used to fail when players were offline.
  - A hider who leaves or is kicked no longer keeps the seeker from winning the round.
  - `/game end` in the middle of a round no longer gives the seeker a win for hiders who were only removed, and there
    is no seek win when the last hiders left rather than being found.
  - A seeker chosen before a round gets no win, and nobody sees end-of-round titles, when that seeker leaves, is
    kicked or logs off, or when the game ends before the round starts.
- GeoGuessr:
  - The Discord post for a public GeoGuessr game no longer fails, and it names the game's world.
  - GeoGuessr no longer freezes the server when a world has fewer usable warps than rounds. The rounds are capped at
    the number of usable warps, and with none, `/game ready` says so and the game stays not ready.
  - A missing `areas.yml`, or a missing section in it, no longer causes an error; it means the whole world.
  - One unreadable warp file or folder no longer stops the rest from being read. The warning names the first problem.
  - Players are teleported into the game's world.
  - A `/game restart` in the middle of a round keeps the hidden sign text, and the round end puts sign text back even
    if the signs switch changed during the round.
  - A broken sign is skipped instead of failing the round.
  - A round sent to nobody still ends at its time limit, and a second `/game round` while one is running does
    nothing.
  - Winner titles are sent once.
- Manhunt:
  - Picking random hunters can no longer freeze the server.
  - Hunt wins go only to hunters who are online. This used to fail with an error.
- Werewolf:
  - Werewolf no longer freezes the server when there are more roles than living players, for example after an
    elimination or a revive.
  - The throwable switch works: when it's off, eggs, snowballs and firework rockets can't be thrown, and they stay in
    the player's inventory.
  - The switches screen works in Werewolf.
  - A revive takes off the skull and the invisibility.
  - A player who left gets no role book. One who was away at the start gets theirs at their next join, and a dead
    player who rejoins gets the skull back on.
  - `/game pardon` with nobody up for a vote no longer fails with an error.
  - The role list shows player names.
  - The head counter on the role screen shows the live count.
- Discord: the "new game" post works (#75). It uses `discord.channel`, `discord.emoji` and `discord.tag` from
  `config.yml`, and the defaults (`Global`, the `ringmcme` emoji and no tag) when the file has no `discord:` section.
  If DiscordSRV is missing or the channel doesn't exist, MiniGames logs one warning at startup instead of failing on
  every game.

### Known issues
- What a game owes a player who was let go while offline is kept in memory only: their saved state, the Race helmet,
  and being shown on Dynmap again. They get it at their next join, but a server stop before that join loses it.
- While a player has a quiz question or a GeoGuessr guess open, everything they type in public chat is held back,
  until they answer, the time runs out, or the question or round ends. Commands are not held back.
- What players type into MiniGames dialogs (quiz answers, GeoGuessr guesses and question forms) travels in a Paper
  event that other plugins can also listen to. MiniGames logs one warning at startup that names every other plugin
  listening to it.
- Players on clients older than 1.21.6, for example through a version-translation plugin on the proxy, can't see
  dialogs, so they can't answer questions, guess, or use the forms.
- Colour codes (`§`) and control characters in a stored question can't be shown in the edit form, so saving the form
  may remove them from that field.
- When MiniGames is loaded by a plugin manager while the server runs, the race marker clean-up and the dialog
  warning wait until the next server start.
- If DiscordSRV isn't connected yet when a game is announced, that post may be skipped, with one warning. Later posts
  go out once it's connected.
- Accepting the same quiz's questions twice adds them to the question table twice, as before.
- Running `/game send` again during its countdown queues a second send, as before.
- In a GeoGuessr area other than `all` with fewer than 5 usable warps, the rounds are set to that number, even when
  the host chose fewer, as before.
- If the server stopped during a GeoGuessr round and its signs weren't restored, the next round that hides signs
  replaces that backup, so run `/game restoresigns` first. `/game restoresigns` during a running round shows that
  round's hidden signs, as before.

### Upgrade notes
- **Requirements:** Paper 26.2 and Java 25, and PluginUtils 2.0.6.
- **Optional plugins:** MiniGames enables without any of them.
  - Guidebook 2.0.1 or newer hides its welcomes during GeoGuessr. With an older Guidebook, or none, MiniGames logs one
    INFO line at startup and doesn't hide them.
  - DiscordSRV sends the "new game" post.
  - MCME-Connect sends the announcement across the network. Without it, the announcement stays on the server.
  - MCME-Warps-Paper supplies GeoGuessr's warps. GeoGuessr can't be readied on a server without its warp folder.
  - Multiverse-Core is listed so that its worlds are loaded before leftover race markers are put back.
  - Dynmap, through PluginUtils, hides players on the map during the games that do that.
  - MiniGames now loads after MysqlInventoryBridge and Dynmap, so at a server stop players are put back before their
    inventory is saved, and shown on the map again while Dynmap still runs.
  - WorldGuard, WorldEdit and a database are no longer needed.
- **Players** need a Minecraft client that can show dialogs: 1.21.6 or newer.
- **Data files are read as before.** Everything under `plugins/MiniGames/` keeps its name and format: quiz files,
  `submitted.json` and the review files, the question table and categories, races, markers, restore files, high
  scores and race times, GeoGuessr's areas, blacklist and sign backup, and the Werewolf config. 3.0 writes the same
  formats, so earlier versions can still read what it wrote, and going back is a jar swap. Back up the folder anyway.
- **Submission files load all their copies.** `submitted.json` and the review files (`r<date>.json`) from earlier
  versions may hold several stacked copies. 3.0 loads the questions of all of them, drops duplicates, and logs one
  warning. The next submission writes `submitted.json` as one copy. A saved quiz file with several copies loads its
  last copy, also with one warning, and is written as one copy the next time it's saved.
- **Files moved aside:**
  - A race restore file that can't be restored, or that names a world the server still doesn't have once it has
    loaded, moves to `Races/restoreData/unreadable/`, with one warning per file. MiniGames doesn't touch it again.
  - A `submitted.json` that can't be loaded completely, an empty one included, is renamed to
    `submitted.json.unreadable-<date>-<time>` next to it, with one warning. When only its last copy is cut off, the
    complete ones are still loaded. If the file can't be renamed either, MiniGames logs a SEVERE error, leaves the
    file alone, and refuses new submissions ("There was an error. Nothing was saved.") until the next restart.
- **High scores:** if `highscore.yml` or `racetime.yml` can't be read, MiniGames logs a SEVERE error and doesn't change
  that file until the next restart. Wins in the meantime aren't saved.
- **Race markers** in the old pre-1.13 format don't load. One error names the file, and the file isn't changed. Save
  the marker again with `/game savemarker`.
- **config.yml:**
  - The `sqlConnection` block is no longer used. Leave it in place while you might go back to an earlier version,
    whose GeoGuessr needs it.
  - New key `geoguessr.warps-folder`, default `plugins/MCME-Warps-Paper/warps`. A relative path starts at the server
    folder.
  - `discord.channel`, `discord.emoji` and `discord.tag` are unchanged. `discord.channel` must name a DiscordSRV
    channel; the default is `Global`, and the default emoji is `ringmcme`.
  - An existing `config.yml` is never rewritten, so the new key won't appear in it, but its default applies.
- **GeoGuessr's blacklist** entries are now compared like guesses. Check that each entry still matches a warp name in
  MCME-Warps.
- **Guidebook:** 3.0 uses only Guidebook's public send event, never its internal classes, and works with Guidebook
  2.0.1 and 2.1.0. Earlier MiniGames versions do use those internal classes, and Guidebook 2.1.0 removes them: a
  GeoGuessr round on MiniGames 2.6.x then fails. So install 3.0 on every server before Guidebook 2.1.0, and don't
  go back to 2.6.x on a server that runs Guidebook 2.1.0.
- **Questions** still need `QuizQuestions/questionCategories.dat`: without it no question can be created or submitted,
  as before.
- **Permissions** are unchanged: `minigames.user`, `minigames.manager` and `minigames.staff`.
- **Log lines** you may see at startup:
  - a warning that DiscordSRV wasn't found, or that it has no channel with the configured name;
  - an INFO line that Guidebook is missing or older than 2.0.1;
  - a warning naming the other plugins that can see what players type into dialogs;
  - a warning for each race restore file moved aside;
  - a warning for a `submitted.json` that holds several copies, or that was renamed aside;
  - a SEVERE error for a high-score file that can't be read.
- **Log lines** you may see during play:
  - a warning for a quiz file that holds several copies, when it's loaded;
  - a warning that the question table holds bytes that aren't valid UTF-8, when questions are loaded from it;
  - a SEVERE error for a marker file in the old format, when a race uses it;
  - one warning per GeoGuessr warp read that names the first warp file or folder it couldn't read, and why;
  - one warning per server run when the Discord channel can't be reached for a post;
  - a warning when a player can't be taken out of an ending game cleanly, or when something a game owed a returning
    player fails. The rest goes ahead, and the player is put back.
