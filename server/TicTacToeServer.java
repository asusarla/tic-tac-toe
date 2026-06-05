import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Random;
import java.util.concurrent.Executors;

/**
 * Tic-Tac-Toe backend.
 *
 * Holds ALL business logic (move validation, win/draw detection, the computer
 * AI) and is the single source of truth for scores, which it persists to disk.
 * The JavaScript frontend is purely a renderer that calls this HTTP API.
 *
 * Run: see run.sh  (javac, then java with the web/ dir as the static root)
 */
public class TicTacToeServer {

    // ----- Game constants -------------------------------------------------
    static final char HUMAN = 'X';   // human always plays X and moves first
    static final char CPU   = 'O';
    static final char EMPTY = '_';

    // The 8 winning lines as board-index triples (board is numbered 0..8).
    static final int[][] WINS = {
        {0, 1, 2}, {3, 4, 5}, {6, 7, 8},   // rows
        {0, 3, 6}, {1, 4, 7}, {2, 5, 8},   // cols
        {0, 4, 8}, {2, 4, 6}               // diagonals
    };

    static final Random RANDOM = new Random();

    // ----- Storage --------------------------------------------------------
    static final Path DATA_DIR     = Paths.get("data");
    static final Path SCORES_FILE  = DATA_DIR.resolve("scores.properties");
    static final Path RESULTS_FILE = DATA_DIR.resolve("results.csv");

    // Aggregate scores, guarded by SCORE_LOCK for thread safety.
    static final Object SCORE_LOCK = new Object();
    static int scoreX = 0, scoreO = 0, scoreD = 0;

    static Path webRoot = Paths.get("web");

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        if (args.length > 1) webRoot = Paths.get(args[1]);

        loadScores();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/move", new MoveHandler());
        server.createContext("/api/scores", new ScoresHandler());
        server.createContext("/", new StaticHandler());   // serves web/ files
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();

        System.out.println("Tic-Tac-Toe server running:");
        System.out.println("  http://localhost:" + port + "/");
        System.out.println("Serving static files from: " + webRoot.toAbsolutePath());
        System.out.println("Storing scores in:        " + SCORES_FILE.toAbsolutePath());
        System.out.println("Press Ctrl+C to stop.");
    }

    // =====================================================================
    //  /api/move  — apply a move, run game logic, return the new state
    // =====================================================================
    static class MoveHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            if (!ex.getRequestMethod().equalsIgnoreCase("POST")) {
                sendJson(ex, 405, "{\"error\":\"POST only\"}");
                return;
            }
            Map<String, String> form = parseForm(readBody(ex));
            String boardStr = form.getOrDefault("board", "_________");
            String mode     = form.getOrDefault("mode", "cpu");
            String level    = form.getOrDefault("level", "hard");
            int moveIdx;
            try {
                moveIdx = Integer.parseInt(form.getOrDefault("move", "-1"));
            } catch (NumberFormatException e) { moveIdx = -1; }

            char[] board = normalizeBoard(boardStr);

            // Reject illegal requests early.
            if (moveIdx < 0 || moveIdx > 8 || board[moveIdx] != EMPTY || checkWin(board) != null || isFull(board)) {
                sendJson(ex, 400, "{\"error\":\"illegal move\"}");
                return;
            }

            // Whose turn is it? X moves first, so equal counts => X to move.
            char current = currentPlayer(board);

            // 1) Apply the player's move.
            board[moveIdx] = current;

            String status = "ongoing";
            int[] winLine = checkWin(board);
            if (winLine != null) {
                status = "win";
                recordResult(current, mode);
            } else if (isFull(board)) {
                status = "draw";
                recordResult(EMPTY, mode);
            } else if (mode.equals("cpu")) {
                // 2) Computer (always O) responds.
                int cpuIdx = level.equals("easy") ? randomMove(board) : bestMove(board);
                if (cpuIdx >= 0) {
                    board[cpuIdx] = CPU;
                    winLine = checkWin(board);
                    if (winLine != null) {
                        status = "win";
                        recordResult(CPU, mode);
                    } else if (isFull(board)) {
                        status = "draw";
                        recordResult(EMPTY, mode);
                    }
                }
            }

            char winner = "win".equals(status) ? board[winLine[0]] : '\0';
            sendJson(ex, 200, stateJson(board, status, winner, winLine));
        }
    }

    // =====================================================================
    //  /api/scores  — GET totals, POST /api/scores/reset to clear
    // =====================================================================
    static class ScoresHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            String path = ex.getRequestURI().getPath();
            if (ex.getRequestMethod().equalsIgnoreCase("POST") && path.endsWith("/reset")) {
                synchronized (SCORE_LOCK) {
                    scoreX = scoreO = scoreD = 0;
                    saveScores();
                }
            }
            sendJson(ex, 200, scoresJson());
        }
    }

    // =====================================================================
    //  Static file server for the web/ frontend
    // =====================================================================
    static class StaticHandler implements HttpHandler {
        @Override public void handle(HttpExchange ex) throws IOException {
            String reqPath = ex.getRequestURI().getPath();
            if (reqPath.equals("/") || reqPath.isEmpty()) reqPath = "/index.html";

            // Resolve safely inside webRoot (block path-traversal).
            Path file = webRoot.resolve(reqPath.substring(1)).normalize();
            if (!file.startsWith(webRoot.toAbsolutePath().normalize())
                    && !file.startsWith(webRoot.normalize())) {
                sendText(ex, 403, "Forbidden");
                return;
            }
            if (!Files.exists(file) || Files.isDirectory(file)) {
                sendText(ex, 404, "Not Found");
                return;
            }
            byte[] body = Files.readAllBytes(file);
            ex.getResponseHeaders().set("Content-Type", contentType(file));
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(body); }
        }
    }

    // ---------------------------------------------------------------------
    //  Game logic
    // ---------------------------------------------------------------------

    static char currentPlayer(char[] b) {
        int x = 0, o = 0;
        for (char c : b) { if (c == 'X') x++; else if (c == 'O') o++; }
        return x == o ? 'X' : 'O';
    }

    /** Returns the 3 winning indices, or null if no winner. */
    static int[] checkWin(char[] b) {
        for (int[] line : WINS) {
            char a = b[line[0]];
            if (a != EMPTY && a == b[line[1]] && a == b[line[2]]) return line;
        }
        return null;
    }

    static boolean isFull(char[] b) {
        for (char c : b) if (c == EMPTY) return false;
        return true;
    }

    /** Easy AI: pick a random empty square. */
    static int randomMove(char[] b) {
        int[] empty = new int[9];
        int n = 0;
        for (int i = 0; i < 9; i++) if (b[i] == EMPTY) empty[n++] = i;
        return n == 0 ? -1 : empty[RANDOM.nextInt(n)];
    }

    /** Hard AI: minimax — returns the optimal move for the CPU. */
    static int bestMove(char[] b) {
        int bestScore = Integer.MIN_VALUE, choice = -1;
        for (int i = 0; i < 9; i++) {
            if (b[i] != EMPTY) continue;
            b[i] = CPU;
            int score = minimax(b, 0, false);
            b[i] = EMPTY;
            if (score > bestScore) { bestScore = score; choice = i; }
        }
        return choice;
    }

    static int minimax(char[] b, int depth, boolean isMax) {
        int[] win = checkWin(b);
        if (win != null) {
            char w = b[win[0]];
            return w == CPU ? 10 - depth : depth - 10;  // win sooner / lose later
        }
        if (isFull(b)) return 0;

        if (isMax) {
            int best = Integer.MIN_VALUE;
            for (int i = 0; i < 9; i++) {
                if (b[i] != EMPTY) continue;
                b[i] = CPU;
                best = Math.max(best, minimax(b, depth + 1, false));
                b[i] = EMPTY;
            }
            return best;
        } else {
            int best = Integer.MAX_VALUE;
            for (int i = 0; i < 9; i++) {
                if (b[i] != EMPTY) continue;
                b[i] = HUMAN;
                best = Math.min(best, minimax(b, depth + 1, true));
                b[i] = EMPTY;
            }
            return best;
        }
    }

    static char[] normalizeBoard(String s) {
        char[] b = new char[9];
        for (int i = 0; i < 9; i++) {
            char c = i < s.length() ? s.charAt(i) : EMPTY;
            b[i] = (c == 'X' || c == 'O') ? c : EMPTY;
        }
        return b;
    }

    // ---------------------------------------------------------------------
    //  Scores & persistence
    // ---------------------------------------------------------------------

    /** Record a finished game. winner == EMPTY means a draw. */
    static void recordResult(char winner, String mode) {
        synchronized (SCORE_LOCK) {
            if (winner == 'X') scoreX++;
            else if (winner == 'O') scoreO++;
            else scoreD++;
            saveScores();
            appendHistory(winner, mode);
        }
    }

    static void loadScores() {
        try {
            if (Files.exists(SCORES_FILE)) {
                Properties p = new Properties();
                try (InputStream in = Files.newInputStream(SCORES_FILE)) { p.load(in); }
                scoreX = Integer.parseInt(p.getProperty("X", "0"));
                scoreO = Integer.parseInt(p.getProperty("O", "0"));
                scoreD = Integer.parseInt(p.getProperty("D", "0"));
            }
        } catch (Exception e) {
            System.err.println("Could not load scores: " + e.getMessage());
        }
    }

    static void saveScores() {
        try {
            Files.createDirectories(DATA_DIR);
            Properties p = new Properties();
            p.setProperty("X", String.valueOf(scoreX));
            p.setProperty("O", String.valueOf(scoreO));
            p.setProperty("D", String.valueOf(scoreD));
            try (OutputStream out = Files.newOutputStream(SCORES_FILE)) {
                p.store(out, "Tic-Tac-Toe aggregate scores");
            }
        } catch (IOException e) {
            System.err.println("Could not save scores: " + e.getMessage());
        }
    }

    /** Append one line per finished game to results.csv. */
    static void appendHistory(char winner, String mode) {
        try {
            Files.createDirectories(DATA_DIR);
            boolean fresh = !Files.exists(RESULTS_FILE);
            String ts = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            String w = winner == EMPTY ? "draw" : String.valueOf(winner);
            StringBuilder sb = new StringBuilder();
            if (fresh) sb.append("timestamp,mode,winner\n");
            sb.append(ts).append(',').append(mode).append(',').append(w).append('\n');
            Files.write(RESULTS_FILE, sb.toString().getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Could not append history: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    //  JSON builders (hand-rolled — structure is fixed, so no library needed)
    // ---------------------------------------------------------------------

    static String stateJson(char[] board, String status, char winner, int[] winLine) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"board\":\"").append(new String(board)).append("\",");
        sb.append("\"status\":\"").append(status).append("\",");
        sb.append("\"winner\":").append(winner == '\0' ? "null" : "\"" + winner + "\"").append(',');
        sb.append("\"winLine\":");
        if (winLine == null) sb.append("null");
        else sb.append('[').append(winLine[0]).append(',').append(winLine[1]).append(',').append(winLine[2]).append(']');
        sb.append(",\"scores\":").append(scoresJson());
        sb.append('}');
        return sb.toString();
    }

    static String scoresJson() {
        synchronized (SCORE_LOCK) {
            return "{\"X\":" + scoreX + ",\"O\":" + scoreO + ",\"D\":" + scoreD + "}";
        }
    }

    // ---------------------------------------------------------------------
    //  HTTP helpers
    // ---------------------------------------------------------------------

    static String readBody(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static Map<String, String> parseForm(String body) {
        Map<String, String> map = new HashMap<>();
        if (body == null || body.isEmpty()) return map;
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
            String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            map.put(k, v);
        }
        return map;
    }

    static void sendJson(HttpExchange ex, int code, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }

    static void sendText(HttpExchange ex, int code, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(body); }
    }

    static String contentType(Path file) {
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".html")) return "text/html; charset=utf-8";
        if (name.endsWith(".js"))   return "text/javascript; charset=utf-8";
        if (name.endsWith(".css"))  return "text/css; charset=utf-8";
        if (name.endsWith(".json")) return "application/json; charset=utf-8";
        return "application/octet-stream";
    }
}
