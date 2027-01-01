![OneTake](.github/images/banner.png)

> [!WARNING]
> **OneTake is new and there is no release yet.** Most of it was built in a few days and tested on one computer, so expect bugs, and things that change.

OneTake is a Minecraft mod that lets your AI make videos of your world. You ask for one, and it plans a story, writes the music, directs players, flies the camera, checks every shot and cuts it all on the beat. You see everything on a timeline in the game, where you can change anything yourself.

![Two shots filmed with OneTake](.github/images/filmed.webp)

*Filmed with OneTake, Iris and Complementary Unbound.*

## What it does

**Whole videos from one sentence**

- Ask for a trailer or a short for TikTok, and get a finished video with a story, music, titles and sounds
- The AI looks at every shot it makes and films bad ones again
- Works with Claude Code, OpenCode and Gemini CLI, right in the game, or with any AI app that can use MCP

**Record now, film later**

- Press `J` to record what you do, and film it again from any side: behind you, from above, in slow motion, as often as you like
- Press `N` while you play to mark a good moment
- The AI can read what happened and make a video of the best parts

**An editor in the game**

- Live picture, timeline, keyframes, undo, and an AI chat next to it
- A timeline with small pictures of every shot: drag, trim, split, copy and zoom, and everything snaps to the beat
- Several projects for every world
- Works without AI too: fly somewhere, press `K`, repeat, press Play
- Ready-made camera moves, slow motion, speed ramps, motion blur and a shaky hand
- Film colours like warm, cinema, night or black and white
- Titles in three styles that come and go when you want, a logo, sounds, and cuts with a dissolve, a flash or a zoom
- Fireworks, lightning, explosions and weather that are only in the picture

**People**

- Directs players who walk, run, fly, fight, dance or cheer, alone or as a crowd
- With their own skins, armour and tools
- Records you as an actor

**Music**

- Writes its own music in five moods, free to use anywhere
- Or finds the beat of your song, so cuts can land on it

It films frame by frame, so videos are smooth even if your game lags, and it puts your screen, time and weather back when it's done.

## Try it anyway

You need:

- Minecraft 26.2 or 26.3 with [Fabric](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api)
- [ffmpeg](https://ffmpeg.org/download.html)
- Java 25, to build the mod
- For the AI chat: [Claude Code](https://claude.com/claude-code), [OpenCode](https://opencode.ai) or [Gemini CLI](https://github.com/google-gemini/gemini-cli), installed and logged in. Claude Code is the only one that is well tested.

Then:

1. Run `./gradlew build` and put `build/libs/onetake-0.1.0.jar` into your `mods` folder.
2. Join a singleplayer world and press `U`, or type `/onetake`. This opens the editor.
3. Ask the AI on the right: *"Make a 20 second video of my castle at sunset."* Or fly with `WASD` and the right mouse button, and press `K` to set keyframes yourself.
4. Press **Make video**.

Your video ends up in `onetake/videos` in your game folder. Put music and logos into `onetake/media`. Replays are in `onetake/replays`, and you can open them from the title screen.

To use another AI app, type `/onetake connect`. It copies a command for Claude Code in the terminal, and settings for every app that can use MCP servers over HTTP. `/onetake off` turns this off again.

## Good to know

- **Servers:** the free camera only works for operators and in creative or spectator mode, so it can't be used to cheat.
- **Safety:** nothing can connect to the mod until you use the chat or `/onetake connect`. After that, only programs on your computer that know your secret token can. Claude can only use OneTake in the chat, not your files. OpenCode and Gemini CLI get the same rule, but that isn't tested yet. OneTake itself uploads nothing, but the AI gets to see the pictures.
- **Cost:** the chat uses your own AI account and its limits.
- **Replays:** they only work with the Minecraft version they were recorded with.
- **Survival:** the game doesn't pause while filming, so stand somewhere safe.
- **Tested on:** Linux only. Windows and Mac should work, but nobody has tried yet.
- **Made with AI:** the code was written by Claude.

## License

[MIT](LICENSE). Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
