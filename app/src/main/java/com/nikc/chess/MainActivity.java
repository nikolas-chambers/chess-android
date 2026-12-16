package com.nikc.chess;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Quantum Knight Chess — offline play against the QuantumKnight engine
 * (single-file C++ engine used as-is via JNI), with two-player local mode.
 * The engine sits behind the ChessEngine interface, so another engine can
 * be added later without touching this activity.
 */
public final class MainActivity extends AppCompatActivity {

    private AppSettings settings;
    private final ChessEngine engine = new QuantumKnightEngine();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Views
    private ChessBoardView boardView;
    private TextView topLabel, bottomLabel, topCaptured, bottomCaptured, statusView, moveListView;
    private View evalWhite, evalBlack;
    private HorizontalScrollView moveScroll;

    // Game state
    private FenBoard board = FenBoard.fromFen(FenBoard.START_FEN);
    private final List<String> fenHistory = new ArrayList<>();   // FEN before each move
    private final List<String> uciHistory = new ArrayList<>();
    private final List<String> sanHistory = new ArrayList<>();
    private final List<Character> capturedByWhite = new ArrayList<>(); // black pieces
    private final List<Character> capturedByBlack = new ArrayList<>(); // white pieces
    private String[] legalMoves = new String[0];
    private String selected = null;
    private Set<String> legalTargets = Collections.emptySet();
    private String lastFrom = null, lastTo = null;
    private volatile boolean thinking = false;
    private volatile boolean gameOver = false;
    private String resultText = null;
    private boolean currentInCheck = false;
    private boolean flippedManual = false;
    private int generation = 0;
    private Runnable hintClearRunnable = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        settings = new AppSettings(this);
        setContentView(R.layout.activity_main);

        boardView = findViewById(R.id.board);
        topLabel = findViewById(R.id.topLabel);
        bottomLabel = findViewById(R.id.bottomLabel);
        topCaptured = findViewById(R.id.topCaptured);
        bottomCaptured = findViewById(R.id.bottomCaptured);
        statusView = findViewById(R.id.status);
        moveListView = findViewById(R.id.moveList);
        moveScroll = findViewById(R.id.moveScroll);
        evalWhite = findViewById(R.id.evalWhite);
        evalBlack = findViewById(R.id.evalBlack);

        View root = findViewById(R.id.root);
        final int baseLeft = root.getPaddingLeft(), baseTop = root.getPaddingTop();
        final int baseRight = root.getPaddingRight(), baseBottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(baseLeft + bars.left, baseTop + bars.top,
                    baseRight + bars.right, baseBottom + bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        boardView.setListener(new ChessBoardView.Listener() {
            @Override public void onSelect(String square) { selectSquare(square); }
            @Override public void onTap(String square) { onTapSquare(square); }
            @Override public void onDrop(String from, String to) { attemptUserMove(from, to); }
        });

        findViewById(R.id.btnNewGame).setOnClickListener(v -> newGame());
        findViewById(R.id.btnUndo).setOnClickListener(v -> undo());
        findViewById(R.id.btnHint).setOnClickListener(v -> showHint());
        findViewById(R.id.btnFlip).setOnClickListener(v -> {
            flippedManual = !flippedManual;
            syncBoardView();
            updateLabels();
        });
        findViewById(R.id.btnResign).setOnClickListener(v -> confirmResign());
        findViewById(R.id.btnSettings).setOnClickListener(v -> showSettings());

        newGame();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    // ---------- orientation / turn helpers ----------

    private boolean defaultFlipped() {
        return settings.mode() == AppSettings.Mode.VS_ENGINE && !settings.playerWhite();
    }

    private boolean effectiveFlipped() {
        return defaultFlipped() ^ flippedManual;
    }

    private boolean userTurn() {
        if (gameOver || thinking) return false;
        if (settings.mode() == AppSettings.Mode.TWO_PLAYER) return true;
        return board.whiteToMove == settings.playerWhite();
    }

    private void syncBoardView() {
        boardView.setPosition(board, effectiveFlipped(), settings.boardTheme(), settings.pieceStyle());
        boardView.setLastMove(lastFrom, lastTo);
    }

    private void syncInteractive() {
        boardView.setInteractive(userTurn());
    }

    // ---------- game flow ----------

    private void newGame() {
        generation++;
        board = FenBoard.fromFen(FenBoard.START_FEN);
        fenHistory.clear();
        uciHistory.clear();
        sanHistory.clear();
        capturedByWhite.clear();
        capturedByBlack.clear();
        legalMoves = new String[0];
        selected = null;
        legalTargets = Collections.emptySet();
        lastFrom = lastTo = null;
        gameOver = false;
        resultText = null;
        currentInCheck = false;
        thinking = false;
        flippedManual = false;
        clearHint();
        boardView.setSelection(null, Collections.<String>emptySet());
        boardView.setCheckSquare(null);
        syncBoardView();
        updateLabels();
        updateCapturedRows();
        updateMoveList();
        updateStatus();
        syncInteractive();
        refreshStateAsync();
        maybeEngineMove();
    }

    private void undo() {
        if (thinking || fenHistory.isEmpty()) return;
        generation++;
        int steps = 1;
        if (settings.mode() == AppSettings.Mode.VS_ENGINE && fenHistory.size() >= 2) steps = 2;
        for (int i = 0; i < steps && !fenHistory.isEmpty(); i++) {
            board = FenBoard.fromFen(fenHistory.remove(fenHistory.size() - 1));
            uciHistory.remove(uciHistory.size() - 1);
            sanHistory.remove(sanHistory.size() - 1);
        }
        rebuildCaptured();
        lastFrom = uciHistory.size() >= 1 ? uciHistory.get(uciHistory.size() - 1).substring(0, 2) : null;
        lastTo = uciHistory.size() >= 1 ? uciHistory.get(uciHistory.size() - 1).substring(2, 4) : null;
        gameOver = false;
        resultText = null;
        thinking = false;
        clearSelection();
        clearHint();
        syncBoardView();
        updateCapturedRows();
        updateMoveList();
        updateStatus();
        syncInteractive();
        refreshStateAsync();
    }

    private void rebuildCaptured() {
        capturedByWhite.clear();
        capturedByBlack.clear();
        FenBoard replay = FenBoard.fromFen(FenBoard.START_FEN);
        for (String uci : uciHistory) {
            boolean white = replay.whiteToMove;
            char cap = replay.applyUci(uci);
            if (cap != 0) {
                if (white) capturedByWhite.add(cap); else capturedByBlack.add(cap);
            }
        }
    }

    private void attemptUserMove(String from, String to) {
        if (!userTurn()) return;
        List<String> candidates = new ArrayList<>();
        for (String m : legalMoves) {
            if (m.startsWith(from) && m.substring(2, 4).equals(to)) candidates.add(m);
        }
        if (candidates.isEmpty()) return;
        if (candidates.size() > 1) {
            showPromotionDialog(from, to, board.whiteToMove);
        } else {
            applyMove(candidates.get(0), legalMoves);
            maybeEngineMove();
        }
    }

    private void applyMove(String uci, String[] legalBefore) {
        String san = board.toSan(uci, Arrays.asList(legalBefore));
        fenHistory.add(board.toFen());
        boolean moverWhite = board.whiteToMove;
        char captured = board.applyUci(uci);
        if (captured != 0) {
            if (moverWhite) capturedByWhite.add(captured); else capturedByBlack.add(captured);
        }
        uciHistory.add(uci);
        sanHistory.add(san);
        lastFrom = uci.substring(0, 2);
        lastTo = uci.substring(2, 4);
        clearSelection();
        clearHint();
        legalMoves = new String[0];
        syncBoardView();
        updateCapturedRows();
        updateMoveList();
        updateStatus();
        syncInteractive();
        refreshStateAsync();
    }

    private void maybeEngineMove() {
        if (gameOver || settings.mode() != AppSettings.Mode.VS_ENGINE) return;
        if (board.whiteToMove == settings.playerWhite()) return;
        thinking = true;
        syncInteractive();
        updateStatus();
        final int gen = generation;
        final String fen = board.toFen();
        final int movetime = settings.movetimeMs();
        final String personality = settings.personality();
        executor.execute(() -> {
            String[] legal = engine.legalMoves(fen);
            String best = engine.bestMove(fen, movetime, 0, personality);
            mainHandler.post(() -> {
                thinking = false;
                if (gen != generation || gameOver || best == null || best.isEmpty()) {
                    syncInteractive();
                    updateStatus();
                    return;
                }
                applyMove(best, legal);
                syncInteractive();
            });
        });
    }

    /** Recompute legal moves / check / eval off-thread, then patch SAN suffix and game end. */
    private void refreshStateAsync() {
        final int gen = generation;
        final String fen = board.toFen();
        executor.execute(() -> {
            String[] legal = engine.legalMoves(fen);
            boolean inCheck = engine.inCheck(fen);
            int eval = engine.evaluate(fen);
            mainHandler.post(() -> {
                if (gen != generation) return;
                legalMoves = legal;
                currentInCheck = inCheck;
                boardView.setCheckSquare(inCheck ? kingSquareOf(board.whiteToMove) : null);
                setEvalBar(eval);
                if (!gameOver) {
                    if (legal.length == 0) {
                        gameOver = true;
                        if (inCheck) {
                            boolean whiteWon = !board.whiteToMove;
                            resultText = resultForWin(whiteWon, "Checkmate");
                        } else {
                            resultText = "Draw — stalemate";
                        }
                    } else if (board.halfmove >= 100) {
                        gameOver = true;
                        resultText = "Draw — fifty-move rule";
                    } else if (insufficientMaterial(board)) {
                        gameOver = true;
                        resultText = "Draw — insufficient material";
                    }
                }
                // SAN check/checkmate suffix for the move just played.
                if (!sanHistory.isEmpty()) {
                    String last = sanHistory.get(sanHistory.size() - 1);
                    if (!last.endsWith("+") && !last.endsWith("#")) {
                        String suffix = "";
                        if (legal.length == 0 && inCheck) suffix = "#";
                        else if (inCheck) suffix = "+";
                        if (!suffix.isEmpty()) {
                            sanHistory.set(sanHistory.size() - 1, last + suffix);
                            updateMoveList();
                        }
                    }
                }
                syncInteractive();
                updateStatus();
            });
        });
    }

    private String resultForWin(boolean whiteWon, String how) {
        if (settings.mode() == AppSettings.Mode.TWO_PLAYER) {
            return how + " · " + (whiteWon ? "White" : "Black") + " wins";
        }
        boolean playerWon = whiteWon == settings.playerWhite();
        return how + " · " + (playerWon ? "You win!" : "QuantumKnight wins");
    }

    private String kingSquareOf(boolean white) {
        char k = white ? 'K' : 'k';
        for (int i = 0; i < 64; i++) {
            if (board.pieces[i] == k) return FenBoard.name(i);
        }
        return null;
    }

    private static boolean insufficientMaterial(FenBoard b) {
        int minors = 0;
        for (int i = 0; i < 64; i++) {
            char p = b.pieces[i];
            if (p == 0 || p == 'K' || p == 'k') continue;
            char t = Character.toLowerCase(p);
            if (t == 'b' || t == 'n') {
                minors++;
            } else {
                return false;
            }
        }
        return minors <= 1;
    }

    // ---------- selection / gestures ----------

    private void selectSquare(String square) {
        if (!userTurn()) return;
        Set<String> targets = new HashSet<>();
        for (String m : legalMoves) {
            if (m.startsWith(square)) targets.add(m.substring(2, 4));
        }
        selected = square;
        legalTargets = targets;
        boardView.setSelection(selected, targets);
    }

    private void clearSelection() {
        selected = null;
        legalTargets = Collections.emptySet();
        boardView.setSelection(null, legalTargets);
    }

    private void onTapSquare(String square) {
        if (!userTurn()) return;
        if (selected != null && legalTargets.contains(square)) {
            attemptUserMove(selected, square);
            return;
        }
        char p = board.pieceAt(square);
        boolean own = p != 0 && ((p >= 'A' && p <= 'Z') == board.whiteToMove);
        if (own) {
            if (square.equals(selected)) clearSelection();
            else selectSquare(square);
        } else {
            clearSelection();
        }
    }

    private void showPromotionDialog(final String from, final String to, boolean white) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Promote to")
                .setView(row)
                .create();
        char[] pieces = white ? new char[]{'Q', 'R', 'B', 'N'} : new char[]{'q', 'r', 'b', 'n'};
        String[] suffixes = {"q", "r", "b", "n"};
        String[] names = {"Queen", "Rook", "Bishop", "Knight"};
        for (int i = 0; i < pieces.length; i++) {
            Button b = new Button(this);
            b.setText(settings.pieceStyle().glyph(pieces[i]) + "\n" + names[i]);
            b.setTextSize(20);
            final String uci = from + to + suffixes[i];
            b.setOnClickListener(v -> {
                dialog.dismiss();
                applyMove(uci, legalMoves);
                maybeEngineMove();
            });
            row.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        dialog.show();
    }

    private void showHint() {
        if (!userTurn() || gameOver) return;
        final int gen = generation;
        final String fen = board.toFen();
        Toast.makeText(this, "Thinking of a hint…", Toast.LENGTH_SHORT).show();
        executor.execute(() -> {
            String hint = engine.bestMove(fen, 1200, 0, settings.personality());
            mainHandler.post(() -> {
                if (gen != generation || hint == null || hint.isEmpty()) return;
                boardView.setHint(hint);
                clearHintRunnable();
                hintClearRunnable = () -> boardView.setHint(null);
                mainHandler.postDelayed(hintClearRunnable, 3000);
            });
        });
    }

    private void clearHint() {
        clearHintRunnable();
        boardView.setHint(null);
    }

    private void clearHintRunnable() {
        if (hintClearRunnable != null) {
            mainHandler.removeCallbacks(hintClearRunnable);
            hintClearRunnable = null;
        }
    }

    private void confirmResign() {
        if (gameOver || sanHistory.isEmpty()) return;
        String who = settings.mode() == AppSettings.Mode.TWO_PLAYER
                ? (board.whiteToMove ? "White" : "Black") + " resigns?"
                : "Resign this game?";
        new AlertDialog.Builder(this)
                .setTitle(who)
                .setMessage(settings.mode() == AppSettings.Mode.TWO_PLAYER
                        ? "The other player wins." : "QuantumKnight wins this one. Rematch?")
                .setPositiveButton("Resign", (d, w) -> {
                    generation++;
                    thinking = false;
                    gameOver = true;
                    boolean whiteWon;
                    if (settings.mode() == AppSettings.Mode.TWO_PLAYER) {
                        whiteWon = !board.whiteToMove;
                    } else {
                        whiteWon = !settings.playerWhite();
                    }
                    resultText = resultForWin(whiteWon, "Resignation");
                    syncInteractive();
                    updateStatus();
                })
                .setNegativeButton("Keep playing", null)
                .show();
    }

    // ---------- UI text updates ----------

    private void updateStatus() {
        String text;
        if (resultText != null) {
            text = resultText;
        } else if (thinking) {
            text = "QuantumKnight is thinking…";
        } else if (settings.mode() == AppSettings.Mode.TWO_PLAYER) {
            text = (currentInCheck ? "Check — " : "") + (board.whiteToMove ? "White" : "Black") + " to move";
        } else if (board.whiteToMove == settings.playerWhite()) {
            text = currentInCheck ? "Check — your move" : "Your move";
        } else {
            text = "QuantumKnight to move";
        }
        statusView.setText(text);
    }

    private void updateLabels() {
        boolean bottomWhite = !effectiveFlipped(); // not flipped -> White at bottom
        topLabel.setText(playerName(!bottomWhite));
        bottomLabel.setText(playerName(bottomWhite));
    }

    private String playerName(boolean white) {
        if (settings.mode() == AppSettings.Mode.TWO_PLAYER) {
            return white ? "White" : "Black";
        }
        if (white == settings.playerWhite()) {
            return "You (" + (white ? "White" : "Black") + ")";
        }
        return "QuantumKnight · " + settings.personality() + " (" + (white ? "White" : "Black") + ")";
    }

    private static int materialValue(char piece) {
        switch (Character.toLowerCase(piece)) {
            case 'p': return 1;
            case 'n': case 'b': return 3;
            case 'r': return 5;
            case 'q': return 9;
            default: return 0;
        }
    }

    private void updateCapturedRows() {
        boolean bottomWhite = !effectiveFlipped();
        int whiteSpoilsValue = 0, blackSpoilsValue = 0;
        for (char c : capturedByWhite) whiteSpoilsValue += materialValue(c);
        for (char c : capturedByBlack) blackSpoilsValue += materialValue(c);
        int diff = whiteSpoilsValue - blackSpoilsValue; // >0 White ahead

        // Each row shows the pieces captured BY the player on that side.
        List<Character> topSpoils = bottomWhite ? capturedByBlack : capturedByWhite;
        List<Character> bottomSpoils = bottomWhite ? capturedByWhite : capturedByBlack;
        topCaptured.setText(spoilsText(topSpoils, diff, !bottomWhite));
        bottomCaptured.setText(spoilsText(bottomSpoils, diff, bottomWhite));
    }

    private CharSequence spoilsText(List<Character> spoils, int diff, boolean rowIsWhite) {
        List<Character> sorted = new ArrayList<>(spoils);
        sorted.sort((a, b) -> Integer.compare(materialValue(b), materialValue(a)));
        SpannableStringBuilder sb = new SpannableStringBuilder();
        PieceStyle style = settings.pieceStyle();
        for (char c : sorted) {
            int start = sb.length();
            sb.append(style.glyph(c));
            boolean victimWhite = c >= 'A' && c <= 'Z';
            sb.setSpan(new ForegroundColorSpan(victimWhite ? 0xFFEFE7DA : 0xFF9A8F7D),
                    start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        int lead = rowIsWhite ? diff : -diff;
        if (lead > 0) sb.append("  +").append(String.valueOf(lead));
        return sb;
    }

    private void updateMoveList() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sanHistory.size(); i++) {
            if (i % 2 == 0) {
                if (sb.length() > 0) sb.append("   ");
                sb.append(i / 2 + 1).append(". ");
            } else {
                sb.append(' ');
            }
            sb.append(sanHistory.get(i));
        }
        moveListView.setText(sb.toString());
        moveScroll.post(() -> moveScroll.fullScroll(View.FOCUS_RIGHT));
    }

    private void setEvalBar(int centipawns) {
        double clamped = Math.max(-1000, Math.min(1000, centipawns));
        double whitePct = 1.0 / (1.0 + Math.exp(-clamped / 300.0)) * 100.0;
        LinearLayout.LayoutParams wp = (LinearLayout.LayoutParams) evalWhite.getLayoutParams();
        LinearLayout.LayoutParams bp = (LinearLayout.LayoutParams) evalBlack.getLayoutParams();
        wp.weight = (float) whitePct;
        bp.weight = (float) (100.0 - whitePct);
        evalWhite.setLayoutParams(wp);
        evalBlack.setLayoutParams(bp);
    }

    // ---------- settings sheet ----------

    private void showSettings() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheet = LayoutInflater.from(this).inflate(R.layout.sheet_settings, null);
        dialog.setContentView(sheet);

        final MaterialButtonToggleGroup gMode = sheet.findViewById(R.id.groupMode);
        final MaterialButtonToggleGroup gSide = sheet.findViewById(R.id.groupSide);
        final MaterialButtonToggleGroup gDiff = sheet.findViewById(R.id.groupDifficulty);
        final MaterialButtonToggleGroup gPers = sheet.findViewById(R.id.groupPersonality);
        final MaterialButtonToggleGroup gBoard = sheet.findViewById(R.id.groupBoard);
        final MaterialButtonToggleGroup gBoard2 = sheet.findViewById(R.id.groupBoard2);
        final MaterialButtonToggleGroup gPieces = sheet.findViewById(R.id.groupPieces);
        final MaterialButton btnSideWhite = sheet.findViewById(R.id.btnSideWhite);
        final MaterialButton btnSideBlack = sheet.findViewById(R.id.btnSideBlack);

        final int[] diffIds = {R.id.btnDiff0, R.id.btnDiff1, R.id.btnDiff2, R.id.btnDiff3};
        final int[] persIds = {R.id.btnPersBotvinnik, R.id.btnPersTal, R.id.btnPersPetrosian, R.id.btnPersSmyslov};
        final boolean[] syncing = {false};
        final boolean[] needsRestart = {false};

        // Sync current values (without firing the handlers below).
        syncing[0] = true;
        gMode.check(settings.mode() == AppSettings.Mode.TWO_PLAYER ? R.id.btnModeTwo : R.id.btnModeEngine);
        gSide.check(settings.playerWhite() ? R.id.btnSideWhite : R.id.btnSideBlack);
        gSide.setEnabled(settings.mode() == AppSettings.Mode.VS_ENGINE);
        btnSideWhite.setEnabled(settings.mode() == AppSettings.Mode.VS_ENGINE);
        btnSideBlack.setEnabled(settings.mode() == AppSettings.Mode.VS_ENGINE);
        gDiff.check(diffIds[settings.difficulty()]);
        for (int i = 0; i < AppSettings.PERSONALITIES.length; i++) {
            if (AppSettings.PERSONALITIES[i].equals(settings.personality())) gPers.check(persIds[i]);
        }
        switch (settings.boardTheme()) {
            case LICHESS_BROWN: gBoard.check(R.id.btnBoardBrown); break;
            case TOURNAMENT_GREEN: gBoard.check(R.id.btnBoardGreen); break;
            case WALNUT: gBoard2.check(R.id.btnBoardWalnut); break;
            case SLATE_BLUE: gBoard2.check(R.id.btnBoardSlate); break;
        }
        switch (settings.pieceStyle()) {
            case CLASSIC: gPieces.check(R.id.btnPiecesClassic); break;
            case IVORY_EBONY: gPieces.check(R.id.btnPiecesIvory); break;
            case OUTLINE: gPieces.check(R.id.btnPiecesOutline); break;
        }
        syncing[0] = false;

        gMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            AppSettings.Mode mode = checkedId == R.id.btnModeTwo
                    ? AppSettings.Mode.TWO_PLAYER : AppSettings.Mode.VS_ENGINE;
            if (mode != settings.mode()) {
                settings.setMode(mode);
                needsRestart[0] = true;
            }
            boolean sideEnabled = mode == AppSettings.Mode.VS_ENGINE;
            gSide.setEnabled(sideEnabled);
            btnSideWhite.setEnabled(sideEnabled);
            btnSideBlack.setEnabled(sideEnabled);
        });
        gSide.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            boolean white = checkedId == R.id.btnSideWhite;
            if (white != settings.playerWhite() && settings.mode() == AppSettings.Mode.VS_ENGINE) {
                settings.setPlayerWhite(white);
                needsRestart[0] = true;
            }
        });
        gDiff.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            for (int i = 0; i < diffIds.length; i++) {
                if (diffIds[i] == checkedId) settings.setDifficulty(i);
            }
        });
        gPers.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            for (int i = 0; i < persIds.length; i++) {
                if (persIds[i] == checkedId) settings.setPersonality(AppSettings.PERSONALITIES[i]);
            }
        });
        gBoard.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            settings.setBoardTheme(checkedId == R.id.btnBoardGreen
                    ? BoardTheme.TOURNAMENT_GREEN : BoardTheme.LICHESS_BROWN);
            syncing[0] = true;
            gBoard2.clearChecked();
            syncing[0] = false;
            applyLooks();
        });
        gBoard2.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            settings.setBoardTheme(checkedId == R.id.btnBoardWalnut
                    ? BoardTheme.WALNUT : BoardTheme.SLATE_BLUE);
            syncing[0] = true;
            gBoard.clearChecked();
            syncing[0] = false;
            applyLooks();
        });
        gPieces.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (syncing[0] || !isChecked) return;
            if (checkedId == R.id.btnPiecesIvory) settings.setPieceStyle(PieceStyle.IVORY_EBONY);
            else if (checkedId == R.id.btnPiecesOutline) settings.setPieceStyle(PieceStyle.OUTLINE);
            else settings.setPieceStyle(PieceStyle.CLASSIC);
            applyLooks();
        });

        dialog.setOnDismissListener(d -> {
            if (needsRestart[0]) {
                Toast.makeText(this, "Starting a new game with the new settings", Toast.LENGTH_SHORT).show();
                flippedManual = false;
                newGame();
            }
            updateLabels();
        });
        dialog.show();
    }

    private void applyLooks() {
        // Board theme + piece style are saved defaults: apply now, persist already done.
        syncBoardView();
        updateCapturedRows();
    }
}
