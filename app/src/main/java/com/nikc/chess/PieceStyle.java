package com.nikc.chess;

/**
 * Piece rendering styles over the standard Unicode chess glyphs
 * (outline set U+2654–2659, filled set U+265A–265F), drawn filled+stroked
 * on canvas so white/black stay readable on every board theme.
 * Saved as the user's default in AppSettings.
 */
public enum PieceStyle {
    CLASSIC("Classic", true, false,
            0xFFFAF7F0, 0xFF222222, 0xFF1B1B1B, 0xFF000000),
    IVORY_EBONY("Ivory & Ebony", false, false,
            0xFFFFF3D6, 0xFF5B4636, 0xFF2E211A, 0xFF000000),
    OUTLINE("Outline", true, true,
            0xFFFFFFFF, 0xFF1B1B1B, 0xFF2B2B2B, 0xFF000000);

    public final String label;
    /** White pieces use outline glyphs (cburnett-like). */
    public final boolean whiteOutlineGlyphs;
    /** Black pieces use outline glyphs too (same set as White, dark fill). */
    public final boolean blackOutlineGlyphs;
    public final int whiteFill, whiteStroke, blackFill, blackStroke;

    PieceStyle(String label, boolean whiteOutlineGlyphs, boolean blackOutlineGlyphs,
               int whiteFill, int whiteStroke, int blackFill, int blackStroke) {
        this.label = label;
        this.whiteOutlineGlyphs = whiteOutlineGlyphs;
        this.blackOutlineGlyphs = blackOutlineGlyphs;
        this.whiteFill = whiteFill;
        this.whiteStroke = whiteStroke;
        this.blackFill = blackFill;
        this.blackStroke = blackStroke;
    }

    static final String WHITE_GLYPHS = "\u2654\u2655\u2656\u2657\u2658\u2659"; // K Q R B N P
    static final String BLACK_GLYPHS = "\u265A\u265B\u265C\u265D\u265E\u265F";

    /** Glyph for a piece char, with text-presentation selector appended. */
    public String glyph(char piece) {
        boolean white = piece >= 'A' && piece <= 'Z';
        char t = Character.toLowerCase(piece);
        int i = "pnbrqk".indexOf(t); // -> reuse order below via map
        // Map to K,Q,R,B,N,P positions in the glyph strings.
        String order = "kqrbnp";
        i = order.indexOf(t);
        if (i < 0) return "";
        boolean outline = white ? whiteOutlineGlyphs : blackOutlineGlyphs;
        if (white) {
            return (outline ? WHITE_GLYPHS.charAt(i) : BLACK_GLYPHS.charAt(i)) + "\uFE0E";
        }
        return (outline ? WHITE_GLYPHS.charAt(i) : BLACK_GLYPHS.charAt(i)) + "\uFE0E";
    }

    public static PieceStyle fromName(String name, PieceStyle fallback) {
        if (name != null) {
            for (PieceStyle s : values()) {
                if (s.name().equals(name)) return s;
            }
        }
        return fallback;
    }
}
