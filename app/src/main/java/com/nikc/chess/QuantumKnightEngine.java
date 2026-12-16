package com.nikc.chess;

/**
 * JNI binding to libquantumknight.so — the unmodified QuantumKnight engine
 * (git submodule "quantum-knight", single-file chess.cpp) plus a thin shim.
 * All native calls are serialized by the shim's mutex; callers additionally
 * funnel every call through one background executor.
 */
public final class QuantumKnightEngine implements ChessEngine {

    static {
        System.loadLibrary("quantumknight");
    }

    private static native String nativeBestMove(String fen, int movetimeMs, int depth, String personality);
    private static native String[] nativeLegalMoves(String fen);
    private static native int nativeEvaluate(String fen);
    private static native boolean nativeInCheck(String fen);
    private static native long nativePerft(String fen, int depth);

    @Override
    public String name() {
        return "QuantumKnight";
    }

    @Override
    public String[] legalMoves(String fen) {
        String[] moves = nativeLegalMoves(fen);
        return moves == null ? new String[0] : moves;
    }

    @Override
    public String bestMove(String fen, int movetimeMs, int depth, String personality) {
        return nativeBestMove(fen, movetimeMs, depth, personality == null ? "" : personality);
    }

    @Override
    public int evaluate(String fen) {
        return nativeEvaluate(fen);
    }

    @Override
    public boolean inCheck(String fen) {
        return nativeInCheck(fen);
    }

    /** Sanity/debug hook (also used to smoke-test the JNI layer). */
    public long perft(String fen, int depth) {
        return nativePerft(fen, depth);
    }
}
