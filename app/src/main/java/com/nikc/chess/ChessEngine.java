package com.nikc.chess;

/**
 * FEN-in / move-out engine contract. QuantumKnight (JNI) is the first
 * implementation; a UCI-subprocess engine or a local two-player "engine"
 * can slot in later without touching the UI or game logic.
 *
 * Implementations must be called from a single background thread:
 * the native engine's state is global and not thread-safe.
 */
public interface ChessEngine {
    String name();

    /** All legal moves for the side to move, as UCI strings (e.g. "e2e4", "e7e8q"). */
    String[] legalMoves(String fen);

    /** Best move (UCI) for the side to move. Exactly one of depth/movetimeMs>0 is honoured; depth>0 wins. */
    String bestMove(String fen, int movetimeMs, int depth, String personality);

    /** Static evaluation in centipawns from White's perspective. */
    int evaluate(String fen);

    /** Is the side to move in check? */
    boolean inCheck(String fen);
}
