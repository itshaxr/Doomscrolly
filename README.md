<img src="src/main/resources/assets/doomscrolly/icon.png" width="96" alt="">

# Doomscrolly

Your TikTok and Instagram Reels on a phone-shaped screen in Minecraft, with sound. Turn the mouse wheel for the next video.

Client-side Fabric mod by @phckd. It isn't made by or connected to TikTok, Instagram or Mojang.

## Download

Get the jar for your Minecraft version from [Releases](https://github.com/itshaxr/Doomscrolly/releases).

| Minecraft | Branch | Needs |
|---|---|---|
| 1.21.11 | [`1.21.11`](https://github.com/itshaxr/Doomscrolly/tree/1.21.11) | Fabric Loader 0.18+, Fabric API |
| 26.3 | [`26.3`](https://github.com/itshaxr/Doomscrolly/tree/26.3) | Fabric Loader 0.20+, Fabric API |

You also need Chrome, Edge or Brave on your computer.

## Controls

| Do this | To |
|---|---|
| **Y** | Show or hide the phone (hiding pauses the video) |
| Turn the wheel | Next or previous video |
| **N**, or click the wheel | Pause or play |
| **H**, or click the wheel twice | Like, or take the like off |
| **J** | Tap and swipe with the mouse, move and resize the phone, change settings, sign in |

With chat open you can also use the phone with your mouse. While the phone shows, the wheel doesn't change your hotbar slot; set **Wheel** in the J panel if you'd rather hold a key. Every key can be changed in Controls.

## Signing in

Press **J**, then **Sign in**. The site opens in a real browser window, and the game comes back when you're done. You can also scan TikTok's QR code right on the in-game phone.

## How it works

- The mod starts your own browser in a window kept off the screen, with a profile of its own. The browser plays the sound; the mod draws its picture in the game. You'll see an extra browser icon in the taskbar.
- Your sign-in stays in that browser profile on your computer: `%LOCALAPPDATA%\Doomscrolly` on Windows, `~/Library/Application Support/Doomscrolly` on Mac, `~/.local/share/doomscrolly` on Linux. Delete the folder to sign out everywhere.
- The mod sends nothing to the Minecraft server. The browser is held to 1.5 MB a second so videos can't crowd out the game.
- It uses the normal websites, so a change to them can break something until the mod is updated.

## Building

`./gradlew build`, with Java 21 for 1.21.11 and Java 25 for 26.3. The jar is in `build/libs`.

Changes are made on `1.21.11`. `python3 tools/port263.py <1.21.11 folder> <26.3 folder>` then makes the 26.3 source from it. The in-game tests are in `src/gametest`, with a stand-in feed in `tools/test`.

## License

[MIT](LICENSE)
