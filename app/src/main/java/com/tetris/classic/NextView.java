package com.tetris.classic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * "下一个" 方块预览。只显示一个方块，居中。
 */
public class NextView extends View {

    // 七种方块配色（与棋盘一致）
    private static final int[] MAIN = {
            0xFF22C6E8, 0xFFFFC531, 0xFFB45CF0, 0xFF5FD12E,
            0xFFFF4242, 0xFF3D7BFF, 0xFFFF8A2B
    };
    private static final int[] HI = {
            0xFF7FE8FF, 0xFFFFE88A, 0xFFD9A8FF, 0xFFA8F58A,
            0xFFFF9E9E, 0xFF8FB8FF, 0xFFFFC48F
    };
    private static final int[] DK = {
            0xFF0E7F9E, 0xFFC4870A, 0xFF7128A8, 0xFF31851A,
            0xFFB01A1A, 0xFF1B47B8, 0xFFC2551A
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private TetrisGame game;

    public NextView(Context c) {
        super(c);
    }

    public NextView(Context c, AttributeSet a) {
        super(c, a);
    }

    public NextView(Context c, AttributeSet a, int d) {
        super(c, a, d);
    }

    public void setGame(TetrisGame g) {
        this.game = g;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (game == null || game.queue.isEmpty()) return;

        int type = game.queue.get(0);
        drawShapeCentered(canvas, type, getWidth(), getHeight());
    }

    private void drawShapeCentered(Canvas canvas, int type, float w, float h) {
        int n = TetrisGame.SHAPE_SIZE_LOCAL[type];
        int[][] cells = TetrisGame.SHAPE_LOCAL[type];

        // 求实际占用边界
        int minX = 99, maxX = -1, minY = 99, maxY = -1;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (cells[y][x] != 0) {
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        if (maxX < 0) return;

        int cols = maxX - minX + 1;
        int rows = maxY - minY + 1;

        float size = Math.min(w / (cols + 0.6f), h / (rows + 0.6f));
        size = Math.min(size, 40f);   // 上限放宽，面板变大后方块也跟着变大

        float shapeW = cols * size;
        float shapeH = rows * size;
        float ox = (w - shapeW) / 2f;
        float oy = (h - shapeH) / 2f;

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (cells[y][x] == 0) continue;
                float px = ox + (x - minX) * size;
                float py = oy + (y - minY) * size;
                drawBlock(canvas, px, py, size, type);
            }
        }
    }

    /** 彩色方块：渐变主色 + 高光 + 暗边 */
    private void drawBlock(Canvas canvas, float px, float py, float size, int type) {
        int i = Math.max(0, Math.min(MAIN.length - 1, type));
        float gap = size > 14 ? 1.2f : 0.6f;
        float l = px + gap, t = py + gap, r = px + size - gap, b = py + size - gap;

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new android.graphics.LinearGradient(
                l, t, l, b, HI[i], MAIN[i], android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(l, t, r, b, paint);
        paint.setShader(null);

        float hiH = Math.max(1.5f, size * 0.14f);
        paint.setColor(0x66FFFFFF);
        canvas.drawRect(l + gap * 0.5f, t + gap * 0.5f, r - gap * 0.5f, t + hiH, paint);

        float dk = Math.max(1.5f, size * 0.11f);
        paint.setColor(DK[i]);
        canvas.drawRect(l, b - dk, r, b, paint);
        canvas.drawRect(r - dk, t, r, b, paint);
    }
}
