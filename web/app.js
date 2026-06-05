// Tic-Tac-Toe frontend.
//
// This file is PURE UI: it renders the board and forwards moves to the Java
// backend. It contains no game rules — win/draw detection, the computer's
// move, and the scoreboard all live on the server (see TicTacToeServer.java).

const boardEl = document.getElementById("board");
const statusEl = document.getElementById("status");
const modeEl = document.getElementById("mode");
const levelEl = document.getElementById("level");
const difficultyEl = document.getElementById("difficulty");
const resetBtn = document.getElementById("reset");
const resetScoresBtn = document.getElementById("resetScores");
const scoreEls = {
  X: document.getElementById("scoreX"),
  O: document.getElementById("scoreO"),
  D: document.getElementById("scoreD"),
};

const EMPTY = "_";

// The only client-side state: the current board string ("_________") and a
// "busy" flag so we ignore clicks while a request is in flight.
let board = EMPTY.repeat(9);
let over = false;
let busy = false;

// ---- Rendering -------------------------------------------------------------

function render(winLine) {
  boardEl.innerHTML = "";
  for (let i = 0; i < 9; i++) {
    const btn = document.createElement("button");
    btn.className = "cell";
    const mark = board[i];
    if (mark !== EMPTY) {
      btn.textContent = mark;
      btn.classList.add(mark.toLowerCase());
      btn.disabled = true;
    } else {
      btn.disabled = over || busy;
      btn.addEventListener("click", () => onCellClick(i));
    }
    if (winLine && winLine.includes(i)) btn.classList.add("win");
    boardEl.appendChild(btn);
  }
}

function setStatus(text) { statusEl.textContent = text; }

function updateScores(scores) {
  if (!scores) return;
  scoreEls.X.textContent = scores.X;
  scoreEls.O.textContent = scores.O;
  scoreEls.D.textContent = scores.D;
}

function currentPlayer() {
  let x = 0, o = 0;
  for (const c of board) { if (c === "X") x++; else if (c === "O") o++; }
  return x === o ? "X" : "O";
}

// ---- Backend calls ---------------------------------------------------------

async function onCellClick(i) {
  if (over || busy || board[i] !== EMPTY) return;
  busy = true;

  // Optimistic UI: show the player's mark immediately for snappiness.
  const player = currentPlayer();
  board = board.substring(0, i) + player + board.substring(i + 1);
  render();
  if (modeEl.value === "cpu") setStatus("Computer is thinking…");

  try {
    const res = await fetch("/api/move", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({
        board: board.substring(0, i) + EMPTY + board.substring(i + 1), // pre-move board
        move: String(i),
        mode: modeEl.value,
        level: levelEl.value,
      }),
    });
    if (!res.ok) throw new Error("Server rejected the move (" + res.status + ")");
    const data = await res.json();
    // Clear busy BEFORE rendering so empty cells are re-enabled for the next move.
    busy = false;
    applyState(data);
  } catch (err) {
    busy = false;
    setStatus("⚠️ " + err.message);
    // Roll back the optimistic mark on failure.
    board = board.substring(0, i) + EMPTY + board.substring(i + 1);
    render();
  }
}

function applyState(data) {
  board = data.board;
  updateScores(data.scores);

  if (data.status === "win") {
    over = true;
    render(data.winLine);
    setStatus(data.winner + " wins! 🎉");
  } else if (data.status === "draw") {
    over = true;
    render(data.winLine);
    setStatus("It's a draw!");
  } else {
    over = false;
    render();
    setStatus(currentPlayer() + "'s turn");
  }
}

async function loadScores() {
  try {
    const res = await fetch("/api/scores");
    updateScores(await res.json());
  } catch { /* backend not reachable yet — ignore */ }
}

async function resetScores() {
  try {
    const res = await fetch("/api/scores/reset", { method: "POST" });
    updateScores(await res.json());
  } catch (err) {
    setStatus("⚠️ Could not reset scores: " + err.message);
  }
}

// ---- Game lifecycle --------------------------------------------------------

function newGame() {
  board = EMPTY.repeat(9);
  over = false;
  busy = false;
  render();
  setStatus("X's turn");
}

function syncControls() {
  difficultyEl.classList.toggle("hidden", modeEl.value !== "cpu");
}

modeEl.addEventListener("change", () => { syncControls(); newGame(); });
levelEl.addEventListener("change", newGame);
resetBtn.addEventListener("click", newGame);
resetScoresBtn.addEventListener("click", resetScores);

syncControls();
newGame();
loadScores();
