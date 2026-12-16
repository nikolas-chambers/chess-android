package com.nikc.chess;

import java.util.List;

/**
 * Minimal board model: the UI owns position state as FEN, and applies UCI
 * moves to it. Legal-move generation and search stay in the engine (single
 * source of truth for the rules); this class is pure FEN bookkeeping —
 * placement, castling rights, en-passant square, half/fullmove clocks —
 * plus SAN rendering from the engine's legal-move list.
 *
 * Internal index: row*8+col, row 0 = rank 8 (top from White's side), col 0 = file a.
 */
public final class FenBoard {

    public static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    final char[] pieces = new char[64];
    boolean whiteToMove = true;
    String castling = "KQkq";
    String epSquare = "-";
    int halfmove = 0;
    int fullmove = 1;

    public FenBoard copy() {
        FenBoard b = new FenBoard();
        System.arraycopy(pieces, 0, b.pieces, 0, 64);
        b.whiteToMove = whiteToMove;
        b.castling = castling;
        b.epSquare = epSquare;
        b.halfmove = halfmove;
        b.fullmove = fullmove;
        return b;
    }

    public static int idx(String square) {
        int col = square.charAt(0) - 'a';
        int rank = square.charAt(1) - '1'; // 0=rank1 .. 7=rank8
        int row = 7 - rank;
        return row * 8 + col;
    }

    public static String name(int index) {
        int row = index / 8, col = index % 8;
        return "" + (char) ('a' + col) + (char) ('1' + (7 - row));
    }

    public char pieceAt(String square) {
        return pieces[idx(square)];
    }

    static boolean isWhite(char p) {
        return p >= 'A' && p <= 'Z';
    }

    public static FenBoard fromFen(String fen) {
        FenBoard b = new FenBoard();
        String[] parts = fen.trim().split("\\s+");
        String[] rows = parts[0].split("/");
        for (int r = 0; r < 8 && r < rows.length; r++) {
            int c = 0;
            for (int i = 0; i < rows[r].length(); i++) {
                char ch = rows[r].charAt(i);
                if (ch >= '1' && ch <= '8') {
                    c += ch - '0';
                } else if (c < 8) {
                    b.pieces[r * 8 + c++] = ch;
                }
            }
        }
        if (parts.length > 1) b.whiteToMove = "w".equals(parts[1]);
        if (parts.length > 2) b.castling = parts[2];
        if (parts.length > 3) b.epSquare = parts[3];
        if (parts.length > 4) {
            try { b.halfmove = Integer.parseInt(parts[4]); } catch (NumberFormatException ignored) { }
        }
        if (parts.length > 5) {
            try { b.fullmove = Integer.parseInt(parts[5]); } catch (NumberFormatException ignored) { }
        }
        return b;
    }

    public String toFen() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int c = 0; c < 8; c++) {
                char p = pieces[r * 8 + c];
                if (p == 0) {
                    empty++;
                } else {
                    if (empty > 0) { sb.append(empty); empty = 0; }
                    sb.append(p);
                }
            }
            if (empty > 0) sb.append(empty);
            if (r < 7) sb.append('/');
        }
        sb.append(whiteToMove ? " w " : " b ");
        sb.append(castling == null || castling.isEmpty() ? "-" : castling);
        sb.append(' ').append(epSquare);
        sb.append(' ').append(halfmove).append(' ').append(fullmove);
        return sb.toString();
    }

    /**
     * Apply a UCI move in place. Returns the captured piece char (0 if none).
     */
    public char applyUci(String uci) {
        String from = uci.substring(0, 2);
        String to = uci.substring(2, 4);
        int fi = idx(from), ti = idx(to);
        char piece = pieces[fi];
        boolean white = isWhite(piece);
        char captured = pieces[ti];

        // En passant: pawn lands on the ep square, captured pawn sits beside `from`.
        boolean isPawn = Character.toLowerCase(piece) == 'p';
        if (isPawn && captured == 0 && to.equals(epSquare)) {
            int capIdx = (fi / 8) * 8 + (ti % 8);
            captured = pieces[capIdx];
            pieces[capIdx] = 0;
        }

        pieces[ti] = piece;
        pieces[fi] = 0;

        if (uci.length() > 4) {
            char promo = Character.toLowerCase(uci.charAt(4));
            pieces[ti] = white ? Character.toUpperCase(promo) : promo;
        }

        // Castling: move the rook too.
        if (Character.toLowerCase(piece) == 'k' && Math.abs((ti % 8) - (fi % 8)) == 2) {
            int row = fi / 8;
            if (ti % 8 == 6) { // kingside
                pieces[row * 8 + 5] = pieces[row * 8 + 7];
                pieces[row * 8 + 7] = 0;
            } else {           // queenside
                pieces[row * 8 + 3] = pieces[row * 8 + 0];
                pieces[row * 8 + 0] = 0;
            }
        }

        // Castling rights.
        String rights = castling == null ? "-" : castling;
        if (piece == 'K') rights = rights.replace("K", "").replace("Q", "");
        if (piece == 'k') rights = rights.replace("k", "").replace("q", "");
        rights = stripForSquare(rights, from);
        rights = stripForSquare(rights, to);
        castling = rights.isEmpty() ? "-" : rights;

        // New en-passant square on a double push.
        epSquare = "-";
        if (isPawn && Math.abs((ti / 8) - (fi / 8)) == 2) {
            epSquare = name(((fi / 8 + ti / 8) / 2) * 8 + (fi % 8));
        }

        halfmove = (isPawn || captured != 0) ? 0 : halfmove + 1;
        if (!whiteToMove) fullmove++;
        whiteToMove = !whiteToMove;
        return captured;
    }

    private static String stripForSquare(String rights, String square) {
        switch (square) {
            case "h1": return rights.replace("K", "");
            case "a1": return rights.replace("Q", "");
            case "h8": return rights.replace("k", "");
            case "a8": return rights.replace("q", "");
            default: return rights;
        }
    }

    /** SAN for `uci` played on this board, using the engine's legal list for disambiguation. Check/mate suffix is added by the caller. */
    public String toSan(String uci, List<String> legalBefore) {
        String from = uci.substring(0, 2);
        String to = uci.substring(2, 4);
        char piece = pieceAt(from);
        char type = Character.toLowerCase(piece);
        int fi = idx(from), ti = idx(to);
        boolean capture = pieces[ti] != 0
                || (type == 'p' && to.equals(epSquare) && pieces[ti] == 0);

        if (type == 'k' && Math.abs((ti % 8) - (fi % 8)) == 2) {
            return (ti % 8 == 6) ? "O-O" : "O-O-O";
        }

        StringBuilder sb = new StringBuilder();
        if (type == 'p') {
            if (capture) sb.append(from.charAt(0)).append('x');
            sb.append(to);
        } else {
            sb.append(Character.toUpperCase(type));
            // Disambiguation: other same-type pieces that can also reach `to`.
            boolean sameFile = false, sameRank = false, anyOther = false;
            if (legalBefore != null) {
                for (String m : legalBefore) {
                    if (m.length() < 4 || m.equals(uci)) continue;
                    if (!m.substring(2, 4).equals(to)) continue;
                    char other = pieceAt(m.substring(0, 2));
                    if (other == 0 || Character.toLowerCase(other) != type) continue;
                    if (isWhite(other) != isWhite(piece)) continue;
                    anyOther = true;
                    if (m.charAt(0) == from.charAt(0)) sameFile = true;
                    if (m.charAt(1) == from.charAt(1)) sameRank = true;
                }
            }
            if (anyOther) {
                if (!sameFile) sb.append(from.charAt(0));
                else if (!sameRank) sb.append(from.charAt(1));
                else sb.append(from);
            }
            if (capture) sb.append('x');
            sb.append(to);
        }
        if (uci.length() > 4) {
            sb.append('=').append(Character.toUpperCase(uci.charAt(4)));
        }
        return sb.toString();
    }
}
