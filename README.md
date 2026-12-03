# PetalTimer

[![build](https://github.com/ImLele69/PetalTimer/actions/workflows/build.yml/badge.svg)](https://github.com/ImLele69/PetalTimer/actions/workflows/build.yml)

A countdown you can put on a table. A rose under a glass bell drops its petals one by one over whatever time
you give it, 30 seconds or a week, and when the last one falls the rose wilts and your commands run. Event
starts, season ends, map reset, whatever you need a clock for

![the last petal](docs/last-petal.gif)

Paper 1.21.8, Java 21, API only. Block displays, no resource pack, no client mods

> **Status: alpha (0.1.0).** Placing, the timer, falling petals, wilting and the end commands work and I've
> filmed them in game. Long timers (days) have only been tested with `skip`, and surviving a restart is in
> the code but I haven't tried it in game yet

## How it works in game

```
/rose create hall 1.4        on the block you're looking at, 1.4 is the scale
/rose start hall 7d          21 petals over 7 days, one every 8 hours
```

That's it. The rose glows red and leaks a bit of red dust while it has petals left. When one is due it comes
off the bloom, drifts down swaying and turning, and lies flat on the base. After the last one the stem bends,
everything on the base turns brown and `on-last-petal` runs. In the gif the night and the lightning are two
extra commands fired right after it

## Commands

| Command | What it does |
|---|---|
| `/rose create <name> [scale]` | from the console: `create <name> <world> x y z [scale]` |
| `/rose start <name> <30s\|10m\|2h\|7d>` | resets the rose and starts the countdown |
| `/rose pause <name>` / `resume <name>` | |
| `/rose skip <name> [n]` | drops the next petals now, handy for testing and filming |
| `/rose reset <name>` | whole again, stopped |
| `/rose remove <name>` | |
| `/rose list` | petals left and time left for each rose |
| `/rose reload` | |

Permission is `petaltimer.admin`, ops have it by default

## Config

```yaml
fall-seconds: 3.5
count-offline: true
particles: true
on-petal: []
on-last-petal:
  - "execute in {world} positioned {x} {y} {z} run title @a[distance=..40] title ..."
```

Commands run from the console. Placeholders are `{rose}`, `{petals}` (how many are left), `{world}`, `{x}`,
`{y}`, `{z}`

## Under the hood

- the rose is 21 thin boxes in three rings, each with its own tilt and a bit of random spread, plus a stem,
  two leaves, a base and a bell. about 30 displays in total, so you can have a lot of them
- petal `i` falls when the elapsed time reaches `(i + 1) * duration / 21`, outer ring first
- a falling petal gets a new transformation every 4 ticks with a matching interpolation duration. the path is
  an eased lerp from where it was on the bloom to a random spot on the base, plus a sway that dies out as it
  gets close to the ground, and a tumble on top. rotation is a slerp from the bloom pose to lying flat
- the petals have a fixed full brightness, that's the glow. when it wilts they go back to world light
- time is counted in server ticks, not wall clock. on a slowed down server (`/tick rate`) the rose slows down
  with everything else, which is what you want when you record at a low tick rate
- with `count-offline` the time between the last save and the server coming back gets added, so a 7 day rose
  doesn't care about restarts. state goes to `roses.yml` every minute and on shutdown
- the displays aren't persistent. they spawn when the world loads and the plugin holds a chunk ticket on the
  rose's chunk, otherwise the countdown would freeze whenever nobody is around

## Limits

- the bell is a box, not a dome. a glass block display is a cube
- with `count-offline` off a crash can lose up to a minute of progress, it saves every minute
- `skip` moves the clock forward so a resume doesn't drop the same petals twice, there's no undo
- one chunk ticket per rose, so don't place a thousand of them

## Build

```bash
./gradlew build
```

The jar ends up in `build/libs/`. Needs JDK 21. `./gradlew test` runs the duration parsing tests

## License

MIT
