package com.nikc.chess;

import android.graphics.Color;

/** Classic board colour schemes. Saved as the user's default in AppSettings. */
public enum BoardTheme {
    LICHESS_BROWN("Lichess Brown", 0xFFF0D9B5, 0xFFB58863),
    TOURNAMENT_GREEN("Tournament Green", 0xFFEAECD2, 0xFF769656),
    WALNUT("Walnut", 0xFFE8DCC8, 0xFF7D5A3C),
    SLATE_BLUE("Slate Blue", 0xFFEAEFF2, 0xFF6D7F96);

    public final String label;
    public final int light;
    public final int dark;
    /** Coordinate text on light squares / on dark squares. */
    public final int coordOnLight;
    public final int coordOnDark;

    BoardTheme(String label, int light, int dark) {
        this.label = label;
        this.light = light;
        this.dark = dark;
        this.coordOnLight = dark;
        this.coordOnDark = light;
    }

    public static BoardTheme fromName(String name, BoardTheme fallback) {
        if (name != null) {
            for (BoardTheme t : values()) {
                if (t.name().equals(name)) return t;
            }
        }
        return fallback;
    }

    static int color(int argb) {
        return Color.argb(Color.alpha(argb), Color.red(argb), Color.green(argb), Color.blue(argb));
    }
}
