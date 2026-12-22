package com.scriptprep.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** The cover of a ready play: its line drawing on a book, drawn the way memostage.com draws it. */
final class CoverView extends View {
    private static final float WIDTH = 96;
    private static final float HEIGHT = 128;
    private static final int INK = 0xFFFFE9DF;

    private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint spine = new Paint();
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path edge = new Path();
    private final Path mark;
    private final int top;
    private final int bottom;

    CoverView(Context context, ReadyTexts.Play play) {
        super(context);
        mark = path(play.mark);
        top = switch (play.look) {
            case "night" -> 0xFF5A3A30;
            case "day" -> 0xFFC97A54;
            default -> 0xFF8E3F26;
        };
        bottom = switch (play.look) {
            case "night" -> 0xFF17131A;
            case "day" -> 0xFF8A3B1E;
            default -> 0xFF4B2016;
        };
        spine.setColor(0x47000000);
        pen.setColor(INK);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(2);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        paper.setShader(new LinearGradient(0, 0, 0, height, top, bottom, Shader.TileMode.CLAMP));
        // A bound edge on the left, open pages on the right.
        float bound = width * 0.055f;
        float open = width * 0.13f;
        edge.reset();
        edge.addRoundRect(new RectF(0, 0, width, height),
            new float[] {bound, bound, open, open, open, open, bound, bound}, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawPath(edge, paper);
        canvas.save();
        canvas.clipPath(edge);
        canvas.drawRect(0, 0, getWidth() * 0.06f, getHeight(), spine);
        canvas.scale(getWidth() / WIDTH, getHeight() / HEIGHT);
        canvas.translate(19, 32);
        canvas.drawPath(mark, pen);
        canvas.restore();
    }

    /** Reads the drawings the exporter writes: absolute M, L, C and Z commands only. */
    static Path path(String data) {
        Path path = new Path();
        java.util.regex.Matcher commands = java.util.regex.Pattern.compile("([MLCZ])([^MLCZ]*)").matcher(data);
        while (commands.find()) {
            String[] parts = commands.group(2).trim().split("[ ,]+");
            float[] n = new float[parts.length];
            if (!commands.group(1).equals("Z")) {
                for (int i = 0; i < parts.length; i++) {
                    n[i] = Float.parseFloat(parts[i]);
                }
            }
            switch (commands.group(1)) {
                case "M" -> path.moveTo(n[0], n[1]);
                case "L" -> path.lineTo(n[0], n[1]);
                case "C" -> path.cubicTo(n[0], n[1], n[2], n[3], n[4], n[5]);
                default -> path.close();
            }
        }
        return path;
    }
}
