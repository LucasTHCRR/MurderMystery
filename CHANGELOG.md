# 1.2.0-RELEASE

Three new modes: Double Up with two murderers and two detectives, Infection and Assassins. Pick one in the config or per arena with `/murder set <arena> mode infection`. `/murder join infection` looks for a free arena with that mode.

The murderer no longer gets Speed at the end of a round. If you want it back, set `extras.murderer-speed-at-survivors` to 1. Servers that never touched the value get the new default too. The old config is kept as `config.yml.bak`.

A lot of options in the config did nothing at all, MySQL for example. They work now. World reset can also replace the whole arena world after a round, run `/murder savetemplate <arena>` once for that.

Fixed:
- your level counted the coins you had left, so buying something in the shop slowed it down
- replays with AdvancedReplay never recorded anything (I could not test this one with AdvancedReplay yet, tell me if it still fails)
- if you lost connection and came back after the round, your inventory was gone
- a round ending in one arena removed the corpses in all the others
- if the world of an arena was not loaded yet, its spawns were deleted from `arenas.yml`
- changes in `messages.yml` were ignored as long as `lang/messages_en.yml` existed

The plugin now updates itself on restart, `auto-update: false` turns that off. Admins see a message when a new version is there. Config, messages, items and scoreboard get new entries on their own now, what you changed stays.
