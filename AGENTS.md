# AGENTS.md

This file is for AI tools that work on this repo, and for people who want to know how it works. Read [CONTRIBUTING.md](.github/CONTRIBUTING.md) as well.

## What OneTake is

A client side Fabric mod that films the player's Minecraft world. There are two ways to use it, and both work on the same timeline:

- **The editor** (`U` or `/onetake`): a live picture, a timeline with shots and keyframes, settings, and a chat with an AI.
- **An MCP server** inside the game, so an AI app can look around, film shots and make the video. The chat in the editor uses it too.

A video is made in three steps: shots on the timeline, takes filmed frame by frame, and one cut video with music. Shots show the world the player is in, or a **replay**: gameplay they recorded before (`J`, and `N` marks a moment).

## Commands

```sh
./gradlew build               # compile, test and package
./gradlew test                # only the unit tests, needs ffmpeg
./gradlew runClient           # Minecraft with the mod
./gradlew runClientGameTest   # films in a real world
```

Warnings are errors (`-Xlint:all -Werror`). CI runs `build` and the game test.

## Where things are

Everything is in `src/client`, below `io.github.wrrfsub.onetake`:

| Package | What it does |
| --- | --- |
| `camera` | Keyframes, and the smooth path between them |
| `acting` | Players in the picture: recorded ones, and ones the AI directs with a `Script` |
| `replay` | Records everything the server sends, and plays it again in a world without a server |
| `project` | `Shot`, `Project` and `Workspace`: the timeline, undo, and saving. A world can have several projects |
| `studio` | Takes over the camera and the clock, and films frame by frame |
| `video` | ffmpeg, takes, titles, cutting, music analysis, checks of the footage |
| `sound` | Writes music and the sounds for cuts, without any samples |
| `scene` | Finds places worth filming, and problems on the camera path |
| `tool` | The MCP tools, and `Production`, which turns shots into videos |
| `mcp` | The MCP server and protocol |
| `editor` | The editor screen. `Timeline` is what the player drags things on, `Filmstrips` makes its small pictures |
| `chat` | Runs the AI programs of the player for the chat: `ClaudeCode`, and `AcpAgent` for programs that speak the Agent Client Protocol |
| `mixin` | The few places where Minecraft itself is changed |

In `src/client/resources/assets/onetake`, `tools/*.json` describe the tools to the AI, `guide.md` teaches it how to make good videos, and `chat.md` is for the chat in the editor. `instructions.md` is what other AI apps see first. Keep it under 2048 characters, because Claude Code cuts off the rest. **These are part of the product.** Change them together with the code, and try them: ask the chat for a whole video and watch it.

## How filming works

`Studio` runs one `Shoot` at a time on the render thread. For every frame, the `FilmClock` moves on by exactly one frame, the camera is placed, and the finished picture goes to ffmpeg. The game can take as long as it wants for a frame, so slow computers get smooth videos too.

- The singleplayer server follows the film clock. `Studio` waits for it, or creatures would jump.
- Filming waits for chunks as long as new ones keep coming.
- The picture is taken after the world is drawn and before menus are.
- Takes are filmed without colours, titles and sounds. Those are added when the video is cut, so changing them needs no new filming. What is in the picture of a take is in `Effects.filmed`.
- The numbers of a `Look` are in `post_effect/look_*.json`. The game uses them for the live picture, and `Look.apply` for the finished video. Both have to give the same colours.
- In a replay, `ReplayWorld` goes to the right moment before every frame. Going back starts from the last checkpoint.
- Actors, lightning and other things that are only in the picture have negative entity numbers.
- Whatever `Stage` and `Atmosphere` change has to be put back at the end, also after an error.

## Rules that are easy to break

- **One jar runs on 26.2 and 26.3.** It's compiled against 26.3, so the compiler can't see what is missing in 26.2. Known differences:
  - GPU classes moved from `com.mojang.blaze3d` to `com.mojang.renderpearl`. Don't use either directly, see `WorldPicture`.
  - Key and mouse button numbers differ, and constants are copied into the jar by the compiler. Get them by name with `InputConstants.getKey("key.keyboard.k")`.
  - 26.3 sends no letters to a widget that didn't ask for them with `Minecraft.onTextInputFocusChange`.
  - The core shaders have different inputs, so our own shaders read the picture with `texelFetch` and `gl_FragCoord`.
  - How an arm swings is in fields in 26.2 and in an object in 26.3, see `Swing`.
  - Test every change that touches Minecraft on both versions.
- **The world and the window have their own sizes.** While the editor is open, `GameRendererMixin` draws the world into a picture of its own. Never change the size of the window for filming.
- **Threads:** tools run on their own threads. Everything that touches the game or the timeline goes through `Game`, everything slow through `Jobs`, because AI apps give up on tools that take longer than a minute.
- **Input from the AI is untrusted.** Check it with `Arguments`, and explain in the error how to do it right, because the AI reads it. File names never lead out of the `onetake` folder.
- **No cheating:** the free camera asks `Permission` first.
- **The player's token** in `config/onetake.json` never goes into logs, errors or command lines.
- **Projects don't change in place.** `Shot` and `Project` are records. Change them through `Workspace`, so that undo and saving work.
- **Every text a player sees** is in `lang/en_us.json`, short and in plain words.

## Code style

- Tabs, and the style of the code around it.
- Few comments. Say why something is there, not what the next line does.
- No abstractions for things that might come later, and no new dependencies without an issue.
- Tests are for behaviour that can break: paths, times, parsing, cutting. Mixins are checked by `MixinTest`.
- Commit titles say what the change does, in plain words, without prefixes.
- No attribution or co-author lines for AI tools in commits.

## Before you say it's done

1. `./gradlew build` passes.
2. You tried it in the game. For the editor look at a screenshot, for filming look at the video.
3. If you couldn't test something, like another system or version, say so.

## Licences

OneTake is MIT. Don't copy code from Flashback (all rights reserved) or ReplayMod (GPL).
