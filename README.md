![OneTake](.github/images/banner.png)

> [!WARNING]
> **OneTake isn't ready to use yet.** It's still being built and tested, there is no release, and things will break or change.

OneTake is a Minecraft mod that lets your AI film your world. You ask for a video, and it finds good places, flies the camera, checks every shot and cuts the video with music.

![Two shots filmed with OneTake](.github/images/filmed.webp)

*Filmed with OneTake, Iris and Complementary Unbound.*

## What it does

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
- An AI app that can use MCP servers over HTTP, like Claude Code

Then:

1. Run `./gradlew build` and put `build/libs/onetake-0.1.0.jar` into your `mods` folder.
2. Join a singleplayer world and type `/onetake`. This turns the mod on and copies a command.
3. Paste the command into a terminal to connect Claude Code. For other apps, click the text in chat to copy their settings.
4. Ask for a video: *"Make a 20 second video of my castle at sunset."*

Your video ends up in `onetake/videos` in your game folder. Put music and logos into `onetake/media`. `/onetake off` turns the mod off again.

## Good to know

- **Servers:** the free camera only works for operators and in creative or spectator mode, so it can't be used to cheat.
- **Safety:** the mod is off until you turn it on. After that, only programs on your computer that know your secret token can connect. OneTake itself uploads nothing, but the AI app you connect gets to see the pictures.
- **Survival:** the game doesn't pause while filming, so stand somewhere safe.
- **Tested on:** Linux only. Windows and Mac should work, but nobody has tried yet.
- **Made with AI:** the code was written by Claude.

## License

[MIT](LICENSE). Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
