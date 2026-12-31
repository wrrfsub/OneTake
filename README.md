![OneTake](.github/images/banner.png)

> [!WARNING]
> **OneTake isn't ready to use yet.** It's still being built and tested, there is no release, and things will break or change. The editor is brand new and hasn't been tested much.

OneTake is a Minecraft mod that lets your AI film your world. You ask for a video, and it finds good places, flies the camera, checks every shot and cuts the video with music. You see it all on a timeline in the game, where you can change anything yourself.

![Two shots filmed with OneTake](.github/images/filmed.webp)

*Filmed with OneTake, Iris and Complementary Unbound.*

## What it does

- Has an editor in the game: live picture, timeline, keyframes and an AI chat
- Works without AI too: fly somewhere, press K, repeat, press Play
- Has ready-made camera moves, like an orbit around what you look at
- Shows which AI you use, and lets you switch the AI and its model
- Films smooth shots frame by frame, even if your game lags
- Checks the camera path first, so it doesn't fly through blocks
- Finds the beat of your music, so cuts can land on it
- Adds a logo and fades
- Puts your screen, time and weather back when it's done

## Try it anyway

You need:

- Minecraft 26.2 or 26.3 with [Fabric](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api)
- [ffmpeg](https://ffmpeg.org/download.html)
- Java 25, to build the mod
- For the AI chat: [Claude Code](https://claude.com/claude-code), [OpenCode](https://opencode.ai) or [Gemini CLI](https://github.com/google-gemini/gemini-cli), installed and logged in. Claude Code is the only one that is well tested.

Then:

1. Run `./gradlew build` and put `build/libs/onetake-0.1.0.jar` into your `mods` folder.
2. Join a singleplayer world and press `U`, or type `/onetake`. This opens the editor.
3. Ask the AI on the right: *"Make a 20 second video of my castle at sunset."* Or fly with WASD and the right mouse button, and press `K` to set keyframes yourself.
4. Press **Make video**.

Your video ends up in `onetake/videos` in your game folder. Put music and logos into `onetake/media`.

To use another AI app, type `/onetake connect`. It copies a command for Claude Code in the terminal, and settings for every app that can use MCP servers over HTTP. `/onetake off` turns this off again.

## Good to know

- **Servers:** the free camera only works for operators and in creative or spectator mode, so it can't be used to cheat.
- **Safety:** nothing can connect to the mod until you use the chat or `/onetake connect`. After that, only programs on your computer that know your secret token can. Claude can only use OneTake in the chat, not your files. OpenCode and Gemini CLI get the same rule, but that isn't tested yet. OneTake itself uploads nothing, but the AI gets to see the pictures.
- **Cost:** the chat uses your own AI account and its limits.
- **Survival:** the game doesn't pause while filming, so stand somewhere safe.
- **Tested on:** Linux only. Windows and Mac should work, but nobody has tried yet.
- **Made with AI:** the code was written by Claude.

## License

[MIT](LICENSE). Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
