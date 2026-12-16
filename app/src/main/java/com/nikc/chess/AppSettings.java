package com.nikc.chess;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * User defaults, persisted across launches: board theme, piece style, game
 * mode, side selection, difficulty and engine personality.
 */
public final class AppSettings {

    public enum Mode { VS_ENGINE, TWO_PLAYER }

    private static final String PREFS = "chess_settings";
    private static final String K_THEME = "board_theme";
    private static final String K_PIECES = "piece_style";
    private static final String K_MODE = "mode";
    private static final String K_SIDE = "player_white";
    private static final String K_DIFFICULTY = "difficulty";
    private static final String K_PERSONALITY = "personality";

    /** Engine think time (ms) per difficulty level 0..3. */
    public static final int[] DIFFICULTY_MOVETIMES_MS = {400, 900, 1800, 3500};
    public static final String[] DIFFICULTY_LABELS = {"Beginner", "Casual", "Strong", "Master"};
    public static final String[] PERSONALITIES = {"Botvinnik", "Tal", "Petrosian", "Smyslov"};

    private final SharedPreferences prefs;

    public AppSettings(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public BoardTheme boardTheme() {
        return BoardTheme.fromName(prefs.getString(K_THEME, null), BoardTheme.LICHESS_BROWN);
    }

    public void setBoardTheme(BoardTheme theme) {
        prefs.edit().putString(K_THEME, theme.name()).apply();
    }

    public PieceStyle pieceStyle() {
        return PieceStyle.fromName(prefs.getString(K_PIECES, null), PieceStyle.CLASSIC);
    }

    public void setPieceStyle(PieceStyle style) {
        prefs.edit().putString(K_PIECES, style.name()).apply();
    }

    public Mode mode() {
        String v = prefs.getString(K_MODE, null);
        if (Mode.TWO_PLAYER.name().equals(v)) return Mode.TWO_PLAYER;
        return Mode.VS_ENGINE;
    }

    public void setMode(Mode mode) {
        prefs.edit().putString(K_MODE, mode.name()).apply();
    }

    public boolean playerWhite() {
        return prefs.getBoolean(K_SIDE, true);
    }

    public void setPlayerWhite(boolean white) {
        prefs.edit().putBoolean(K_SIDE, white).apply();
    }

    public int difficulty() {
        int d = prefs.getInt(K_DIFFICULTY, 1);
        return Math.max(0, Math.min(DIFFICULTY_MOVETIMES_MS.length - 1, d));
    }

    public void setDifficulty(int level) {
        prefs.edit().putInt(K_DIFFICULTY, level).apply();
    }

    public int movetimeMs() {
        return DIFFICULTY_MOVETIMES_MS[difficulty()];
    }

    public String personality() {
        String p = prefs.getString(K_PERSONALITY, PERSONALITIES[0]);
        for (String known : PERSONALITIES) {
            if (known.equals(p)) return p;
        }
        return PERSONALITIES[0];
    }

    public void setPersonality(String personality) {
        prefs.edit().putString(K_PERSONALITY, personality).apply();
    }
}
