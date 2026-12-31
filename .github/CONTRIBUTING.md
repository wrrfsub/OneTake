# Contributing to OneTake

Thanks for helping! OneTake is young, so bug reports from real worlds and computers are as useful as code. Nobody has tried it on Windows or macOS yet, for example.

## Before you write code

- **Small fixes:** just open a pull request.
- **Anything bigger**, like a new tool, a new panel or a new dependency: open an [issue](https://github.com/wrrfsub/OneTake/issues/new/choose) first, so you don't build something that won't be merged.
- **Security problems:** never in public, see [SECURITY.md](SECURITY.md).

## Set it up

You need Java 25 and [ffmpeg](https://ffmpeg.org/download.html).

```sh
git clone https://github.com/wrrfsub/OneTake.git && cd OneTake
./gradlew build               # compiles, runs the tests and makes the jar in build/libs
./gradlew runClient           # starts Minecraft with the mod
./gradlew runClientGameTest   # films in a real world, takes a few minutes
```

[AGENTS.md](../AGENTS.md) explains how the code is organised and what to watch out for. It's written for AI tools, but it's the best introduction for people too.

## Pull requests

- One change per pull request.
- Fill in the template. Pictures or a short video say more than text when you change the editor or the footage.
- Add a test when you change behaviour.
- The commit title says what the change does, like `Find the beat of music and cut exactly on it`.

## Using AI

OneTake itself was written with AI, so of course you can use it too. The same rules apply to all of us:

- You're responsible for what you submit. Read every line, and be able to explain it.
- Try it in the game. Code that only compiles isn't tested.
- Say so if an AI wrote a large part of it.
- No issues or pull requests from agents that run on their own.

## Other people's code

Don't copy code from other mods unless their licence allows it. Flashback is all rights reserved and ReplayMod is GPL, so both are off limits here. Learning from how they feel to use is fine.
