package com.nikc.chess;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.Collections;
import java.util.Set;

/**
 * Canvas chessboard in the Lichess manner: tap-tap or drag to move, legal-move
 * dots (rings on captures), last-move / check / selection highlights, hint
 * arrow, coordinates inside the edge squares. All game rules live in the
 * activity/engine; this view only renders state and reports gestures.
 */
public final class ChessBoardView extends View {

    public interface Listener {
        /** A piece was pressed/selected (drag start or tap on own piece). */
        void onSelect(String square);
        /** Tap on a square that was not a drag-drop. */
        void onTap(String square);
        /** Drag released on `to` while holding `from`. */
        void onDrop(String from, String to);
    }

    private Listener listener;
    private FenBoard board = FenBoard.fromFen(FenBoard.START_FEN);
    private boolean flipped = false;
    private BoardTheme theme = BoardTheme.LICHESS_BROWN;
    private PieceStyle pieceStyle = PieceStyle.CLASSIC;
    private String selected = null;
    private Set<String> legalTargets = Collections.emptySet();
    private String lastFrom = null, lastTo = null;
    private String hintUci = null;
    private String checkSquare = null;
    private boolean interactive = true;

    // Drag state
    private String dragFrom = null;
    private float dragX, dragY;
    private float downX, downY;
    private boolean potentiallyDragging = false;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coordPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pieceFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pieceStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ChessBoardView(Context context) {
        super(context);
        init();
    }

    public ChessBoardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        pieceFill.setTextAlign(Paint.Align.CENTER);
        pieceStroke.setTextAlign(Paint.Align.CENTER);
        pieceStroke.setStyle(Paint.Style.STROKE);
        coordPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setFocusable(true);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setPosition(FenBoard board, boolean flipped, BoardTheme theme, PieceStyle style) {
        this.board = board;
        this.flipped = flipped;
        this.theme = theme;
        this.pieceStyle = style;
        invalidate();
    }

    public void setSelection(String selected, Set<String> legalTargets) {
        this.selected = selected;
        this.legalTargets = legalTargets == null ? Collections.<String>emptySet() : legalTargets;
        invalidate();
    }

    public void setLastMove(String from, String to) {
        this.lastFrom = from;
        this.lastTo = to;
        invalidate();
    }

    public void setHint(String hintUci) {
        this.hintUci = hintUci;
        invalidate();
    }

    public void setCheckSquare(String square) {
        this.checkSquare = square;
        invalidate();
    }

    public void setInteractive(boolean interactive) {
        this.interactive = interactive;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, w);
    }

    private float square() {
        return getWidth() / 8f;
    }

    /** Display (x,y in 0..7) -> internal board index. */
    private int displayToIndex(int dx, int dy) {
        int col = flipped ? 7 - dx : dx;
        int row = flipped ? 7 - dy : dy;
        return row * 8 + col;
    }

    /** Internal board index -> display cell. Returns {dx, dy}. */
    private int[] indexToDisplay(int index) {
        int row = index / 8, col = index % 8;
        int dx = flipped ? 7 - col : col;
        int dy = flipped ? 7 - row : row;
        return new int[]{dx, dy};
    }

    private String squareAt(float x, float y) {
        float s = square();
        if (s <= 0) return null;
        int dx = (int) (x / s), dy = (int) (y / s);
        if (dx < 0 || dx > 7 || dy < 0 || dy > 7) return null;
        return FenBoard.name(displayToIndex(dx, dy));
    }

    static boolean isLightSquare(int index) {
        return ((index / 8) + (index % 8)) % 2 == 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float s = square();
        if (s <= 0) return;

        pieceFill.setTextSize(s * 0.82f);
        pieceStroke.setTextSize(s * 0.82f);
        pieceStroke.setStrokeWidth(s * 0.045f);
        coordPaint.setTextSize(s * 0.30f);

        // Squares + coordinates + pieces.
        for (int dy = 0; dy < 8; dy++) {
            for (int dx = 0; dx < 8; dx++) {
                int index = displayToIndex(dx, dy);
                boolean light = isLightSquare(index);
                fillPaint.setColor(light ? theme.light : theme.dark);
                canvas.drawRect(dx * s, dy * s, (dx + 1) * s, (dy + 1) * s, fillPaint);

                char p = board.pieces[index];
                String sqName = FenBoard.name(index);
                drawOverlays(canvas, dx, dy, s, sqName, p != 0);

                if (dx == 0) {
                    coordPaint.setColor(light ? theme.coordOnLight : theme.coordOnDark);
                    canvas.drawText(String.valueOf(sqName.charAt(1)),
                            dx * s + s * 0.06f, dy * s + s * 0.30f, coordPaintLeft(coordPaint));
                }
                if (dy == 7) {
                    coordPaint.setColor(light ? theme.coordOnLight : theme.coordOnDark);
                    canvas.drawText(String.valueOf(sqName.charAt(0)),
                            (dx + 1) * s - s * 0.24f, (dy + 1) * s - s * 0.07f, coordPaint);
                }

                if (p != 0 && !(potentiallyDragging && sqName.equals(dragFrom))) {
                    drawPiece(canvas, p, dx * s + s / 2f, dy * s + s / 2f);
                }
            }
        }

        if (hintUci != null && hintUci.length() >= 4) {
            drawHintArrow(canvas, s);
        }
        if (potentiallyDragging && dragFrom != null) {
            char p = board.pieceAt(dragFrom);
            if (p != 0) drawPiece(canvas, p, dragX, dragY - s * 0.35f);
        }
    }

    private Paint coordPaintLeft(Paint p) {
        p.setTextAlign(Paint.Align.LEFT);
        return p;
    }

    private void drawOverlays(Canvas canvas, int dx, int dy, float s, String sqName, boolean occupied) {
        float left = dx * s, top = dy * s;
        if (sqName.equals(lastFrom) || sqName.equals(lastTo)) {
            overlayPaint.setColor(0x29F2C14E);
            canvas.drawRect(left, top, left + s, top + s, overlayPaint);
        }
        if (sqName.equals(checkSquare)) {
            overlayPaint.setColor(0x59E53935);
            canvas.drawRect(left, top, left + s, top + s, overlayPaint);
        }
        if (sqName.equals(selected)) {
            overlayPaint.setColor(0x4DF2C14E);
            canvas.drawRect(left, top, left + s, top + s, overlayPaint);
            overlayPaint.setStyle(Paint.Style.STROKE);
            overlayPaint.setColor(0xB3F2C14E);
            overlayPaint.setStrokeWidth(s * 0.06f);
            canvas.drawRect(left + s * 0.03f, top + s * 0.03f,
                    left + s * 0.97f, top + s * 0.97f, overlayPaint);
            overlayPaint.setStyle(Paint.Style.FILL);
        }
        if (selected != null && legalTargets.contains(sqName)) {
            if (occupied) {
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setStrokeWidth(s * 0.07f);
                dotPaint.setColor(0x59000000);
                canvas.drawCircle(left + s / 2f, top + s / 2f, s * 0.42f, dotPaint);
            } else {
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(0x59000000);
                canvas.drawCircle(left + s / 2f, top + s / 2f, s * 0.13f, dotPaint);
            }
            dotPaint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawPiece(Canvas canvas, char piece, float cx, float cy) {
        String glyph = pieceStyle.glyph(piece);
        if (glyph.isEmpty()) return;
        boolean white = piece >= 'A' && piece <= 'Z';
        Paint.FontMetrics fm = pieceFill.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        pieceFill.setColor(white ? pieceStyle.whiteFill : pieceStyle.blackFill);
        canvas.drawText(glyph, cx, baseline, pieceFill);
        pieceStroke.setColor(white ? pieceStyle.whiteStroke : pieceStyle.blackStroke);
        canvas.drawText(glyph, cx, baseline, pieceStroke);
    }

    private void drawHintArrow(Canvas canvas, float s) {
        int[] a = indexToDisplay(FenBoard.idx(hintUci.substring(0, 2)));
        int[] b = indexToDisplay(FenBoard.idx(hintUci.substring(2, 4)));
        float x1 = a[0] * s + s / 2f, y1 = a[1] * s + s / 2f;
        float x2 = b[0] * s + s / 2f, y2 = b[1] * s + s / 2f;
        arrowPaint.setColor(0xCCF2C14E);
        arrowPaint.setStyle(Paint.Style.STROKE);
        arrowPaint.setStrokeWidth(s * 0.14f);
        arrowPaint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(x1, y1, x2, y2, arrowPaint);
        // Arrowhead.
        double ang = Math.atan2(y2 - y1, x2 - x1);
        float hs = s * 0.34f;
        Path head = new Path();
        head.moveTo(x2, y2);
        head.lineTo((float) (x2 - hs * Math.cos(ang - 0.45)), (float) (y2 - hs * Math.sin(ang - 0.45)));
        head.lineTo((float) (x2 - hs * Math.cos(ang + 0.45)), (float) (y2 - hs * Math.sin(ang + 0.45)));
        head.close();
        arrowPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(head, arrowPaint);
    }

    private boolean isMovablePiece(String square) {
        if (square == null) return false;
        char p = board.pieceAt(square);
        if (p == 0) return false;
        boolean white = p >= 'A' && p <= 'Z';
        return white == board.whiteToMove;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!interactive || listener == null) {
            return super.onTouchEvent(event);
        }
        float s = square();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = event.getX();
                downY = event.getY();
                String sq = squareAt(downX, downY);
                potentiallyDragging = isMovablePiece(sq);
                if (potentiallyDragging) {
                    dragFrom = sq;
                    dragX = downX;
                    dragY = downY;
                    listener.onSelect(sq);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (potentiallyDragging) {
                    dragX = event.getX();
                    dragY = event.getY();
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean wasDragging = potentiallyDragging;
                potentiallyDragging = false;
                float dist = (float) Math.hypot(event.getX() - downX, event.getY() - downY);
                String from = dragFrom;
                dragFrom = null;
                if (wasDragging && from != null && dist > s * 0.45f) {
                    String to = squareAt(event.getX(), event.getY());
                    if (to != null && !to.equals(from)) {
                        listener.onDrop(from, to);
                    } else {
                        listener.onTap(from);
                    }
                } else {
                    String sq = squareAt(event.getX(), event.getY());
                    if (sq != null) listener.onTap(sq);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                potentiallyDragging = false;
                dragFrom = null;
                invalidate();
                return true;
            }
            default:
                return super.onTouchEvent(event);
        }
    }
}
