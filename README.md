# Tic-Tac-Toe

Tic-tac-toe with an unbeatable computer opponent. This repo ships **two versions**:

1. **Standalone** (`index.html`) — a single self-contained file; all logic runs in the browser. Zero setup.
2. **Full-stack** (`web/` + `server/`) — a JavaScript UI backed by a Java server that owns all game logic and persists scores to disk.

## Features

- **1-Player mode** — play against the computer.
  - **Hard** difficulty uses the [minimax](https://en.wikipedia.org/wiki/Minimax) algorithm, so the AI is unbeatable (the best you can do is draw).
  - **Easy** difficulty plays random moves.
- **2-Player mode** — pass-and-play on the same device.
- **Win/draw detection** with the winning line highlighted.
- **Scoreboard** tracking X wins, O wins, and draws. In the full-stack version these are stored server-side and survive restarts.

---

## Version 1: Standalone (no backend)

Everything — markup, styles, and game logic — lives in a single `index.html` file. Just open it:

```bash
open index.html        # macOS
xdg-open index.html    # Linux
start index.html       # Windows
```

Scores in this version are kept in memory only and reset on page reload.

---

## Version 2: Full-stack (JavaScript UI + Java backend)

The same game split into a client-server app:

- **Frontend** (`web/`) — pure UI. Renders the board, captures clicks, displays status and scores. Contains **no game rules**; every move is sent to the backend and it renders whatever comes back.
- **Backend** (`server/TicTacToeServer.java`) — owns **all** business logic: move validation, win/draw detection, and the computer AI (Easy = random, Hard = minimax). It is the single source of truth for scores.
- **Storage** (`data/`, created at runtime) — scores persisted to disk so they survive restarts; every finished game is also logged.

Built on the JDK's built-in HTTP server — **no Maven, Gradle, or third-party dependencies**. Requires a JDK (tested on Java 12).

### Run it

```bash
./run.sh           # compiles and starts on http://localhost:8080
./run.sh 9000      # use a different port
```

Then open <http://localhost:8080/>.

To compile and run manually instead of using the script:

```bash
javac -d out server/TicTacToeServer.java
java -cp out TicTacToeServer 8080 web
```

### Project layout

```
.
├── index.html                 # Standalone version (Version 1)
├── web/                       # Frontend for the full-stack version
│   ├── index.html             #   UI markup + styles
│   └── app.js                 #   UI logic; calls the backend, no game rules
├── server/
│   └── TicTacToeServer.java   # Java backend: HTTP API + game logic + storage
├── run.sh                     # Compile + launch helper
└── data/                      # Created at runtime (git-ignored)
    ├── scores.properties      #   Aggregate X / O / draw totals
    └── results.csv            #   One row per finished game: timestamp,mode,winner
```

### HTTP API

| Method & path           | Body (form-encoded)                          | Returns |
|-------------------------|----------------------------------------------|---------|
| `POST /api/move`        | `board` (9 chars, `_`/`X`/`O`), `move` (0–8), `mode` (`cpu`\|`2p`), `level` (`hard`\|`easy`) | Updated game state as JSON |
| `GET /api/scores`       | —                                            | `{"X":n,"O":n,"D":n}` |
| `POST /api/scores/reset`| —                                            | Reset scores as JSON |

**Move response shape:**

```json
{
  "board": "XXOO_____",
  "status": "ongoing | win | draw",
  "winner": "X | O | null",
  "winLine": [0, 1, 2],
  "scores": { "X": 1, "O": 0, "D": 0 }
}
```

The board is numbered 0–8, left-to-right, top-to-bottom:

```
 0 | 1 | 2
-----------
 3 | 4 | 5
-----------
 6 | 7 | 8
```

---

## License

MIT
