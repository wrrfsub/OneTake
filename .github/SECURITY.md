# Security

OneTake opens a port on your own computer so an AI can control the camera, and it starts programs like ffmpeg. If you find a way to misuse that, please tell us privately.

## Report a problem

[Report it on GitHub](https://github.com/wrrfsub/OneTake/security/advisories/new). Please don't open a public issue. Say what's affected, how to make it happen, and what somebody could do with it.

This is a hobby project, so there is no guaranteed answer time, but these reports come first. Only the newest version gets fixes.

## What has to stay true

A way around any of these is a security problem:

- The server only listens on `127.0.0.1`, and needs the secret token from `config/onetake.json`.
- Websites can't reach it through the browser.
- The AI can only read and write inside the `onetake` folder.
- The AI in the chat only gets the tools of OneTake, not your files or a terminal.
- On servers, the free camera only works for operators and in creative or spectator mode.
