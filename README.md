# Tic-Tac-Toe

A clean, single-file tic-tac-toe game that runs in any web browser — no build step, no dependencies.

## Play

Open `index.html` in your browser:

```bash
open index.html        # macOS
xdg-open index.html    # Linux
start index.html       # Windows
```

## Features

- **1-Player mode** — play against the computer.
  - **Hard** difficulty uses the [minimax](https://en.wikipedia.org/wiki/Minimax) algorithm, so the AI is unbeatable (the best you can do is draw).
  - **Easy** difficulty plays random moves.
- **2-Player mode** — pass-and-play on the same device.
- **Win/draw detection** with the winning line highlighted.
- **Scoreboard** tracking X wins, O wins, and draws across rounds.

## Tech

Plain HTML, CSS, and vanilla JavaScript in a single `index.html` file. Everything — markup, styles, and game logic — lives in one place for zero-setup portability.

## License

MIT
