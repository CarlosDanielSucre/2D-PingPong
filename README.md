# Turbo Pong '97

A Pong game with a 90s arcade look, written in plain Java (Swing / Java2D) with no external libraries.

![Gameplay](docs/play.png)

## Features

- CPU opponent with three difficulty levels (Easy / Normal / Hard)
- Scoreboard, first to 7 points wins, serve countdown and game-over screen
- Angle-based paddle bounces: where the ball hits the paddle decides where it goes
- Ball speed ramps up on every hit
- Retro presentation: mowed-grass field, beveled paddles, pixel-style text,
  extruded arcade title, CRT scanlines and vignette
- Particles, ball trail and screen shake on hits and goals
- 8-bit style square-wave sound effects (generated in code, no audio files)
- Pause, mute and difficulty selection
## Controls

| Key | Action |
| --- | --- |
| `W` / `S` or `Up` / `Down` | Move paddle |
| `Enter` | Start / back to title after a match |
| `1` `2` `3` or `Left` / `Right` | Select difficulty (title screen) |
| `P` | Pause |
| `M` | Toggle sound |
| `Esc` | Back to title |

## Run

Requires JDK 11 or newer.

```bash
javac -d out src/game/pingpong/*.java
java -cp out game.pingpong.Main
```

## How it works

- **Game loop:** a `javax.swing.Timer` (~60 FPS) calls `update()` and `repaint()` on the
  Event Dispatch Thread, so game state is never touched from two threads.
- **Input:** key handlers only toggle `up` / `down` flags. Movement and wall collision
  are resolved in `update()` (move, then clamp), which avoids paddles sticking or escaping.
- **Collision:** axis-aligned bounding boxes. After a paddle hit the ball is pushed out of
  the paddle, and the hit is only processed while the ball moves toward it, so it can't
  get stuck inside.
- **CPU AI:** follows the ball at a limited speed with a random aiming error that is
  re-rolled on every player hit; difficulty changes speed and error.
## Project structure

```
src/game/pingpong/
  Main.java        window setup
  SimpleGame.java  game logic, rendering and input
```
 
