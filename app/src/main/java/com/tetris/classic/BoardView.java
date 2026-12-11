package com.tetris.classic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * 棋盘绘制视图。
 * 复古单色风格：近白底 + 纯黑方块，方块用亮边/暗边做出立体感。
 */
public class BoardView extends View {

    // ── 爆炸粒子 ──
    /** 单个碎片 */
    private static class Particle {
        float x, y;        // 位置（px）
        float vx, vy;      // 速度（px/秒）
        float size;        // 尺寸
        float rot;         // 旋转角
        float rotV;        // 角速度
        int color;         // 颜色
        float life;        // 剩余寿命 0..1
        float decay;       // 每秒衰减
    }

    private final java.util.List<Particle> particles = new java.util.ArrayList<>();
    private long lastParticleTick;
    private boolean wasClearing;
    private static final int PARTICLES_PER_CELL = 12;

    // 配色：深色科技棋盘 + 七彩方块（火拼俄罗斯风格）
    private static final int COLOR_CELL_BG = 0xFF060A12;   // 棋盘底色（更深，与背景拉开）
    private static final int COLOR_GRID = 0xFF2A3D5C;      // 网格线（提亮，边界感更强）
    private static final int COLOR_CLEAR_FLASH = 0xFFFFFFFF;

    // 七种方块的主色、亮边、暗边（索引对应 TetrisGame 的 type）
    private static final int[] BLOCK_MAIN = {
            0xFF22C6E8,  // 0: I 青蓝
            0xFFFFC531,  // 1: O 金黄
            0xFFB45CF0,  // 2: T 紫罗兰
            0xFF5FD12E,  // 3: S 翠绿
            0xFFFF4242,  // 4: Z 正红
            0xFF3D7BFF,  // 5: J 宝蓝
            0xFFFF8A2B   // 6: L 橙
    };
    private static final int[] BLOCK_HI = {
            0xFF7FE8FF, 0xFFFFE88A, 0xFFD9A8FF, 0xFFA8F58A,
            0xFFFF9E9E, 0xFF8FB8FF, 0xFFFFC48F
    };
    private static final int[] BLOCK_DK = {
            0xFF0E7F9E, 0xFFC4870A, 0xFF7128A8, 0xFF31851A,
            0xFFB01A1A, 0xFF1B47B8, 0xFFC2551A
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint();

    private TetrisGame game;
    private float cell;

    public BoardView(Context context) {
        super(context);
        init();
    }

    public BoardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BoardView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(1.2f);
        gridPaint.setColor(COLOR_GRID);
        setBackgroundColor(COLOR_CELL_BG);
    }

    public void setGame(TetrisGame g) {
        this.game = g;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);

        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);

        float byW = (wMode == MeasureSpec.UNSPECIFIED) ? Float.MAX_VALUE : w / (float) TetrisGame.COLS;
        float byH = (hMode == MeasureSpec.UNSPECIFIED) ? Float.MAX_VALUE : h / (float) TetrisGame.ROWS;

        float c = Math.min(byW, byH);

        int nw = (int) (c * TetrisGame.COLS);
        int nh = (int) (c * TetrisGame.ROWS);
        setMeasuredDimension(nw, nh);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (game == null) return;

        // 与 onMeasure 保持同一套计算，格子严格等宽等高
        float w = getWidth();
        float h = getHeight();
        cell = Math.min(w / TetrisGame.COLS, h / TetrisGame.ROWS);
        if (cell <= 0) return;

        // 网格
        for (int x = 1; x < TetrisGame.COLS; x++) {
            float px = x * cell;
            canvas.drawLine(px, 0, px, h, gridPaint);
        }
        for (int y = 1; y < TetrisGame.ROWS; y++) {
            float py = y * cell;
            canvas.drawLine(0, py, w, py, gridPaint);
        }

        boolean clearing = game.mode == TetrisGame.MODE_CLEARING;

        // 检测消行起始帧：clearTimer 按毫秒累积，改用状态跳变判断
        if (clearing && !wasClearing && !game.clearingRows.isEmpty()) {
            spawnExplosion();
        }
        wasClearing = clearing;

        // 已落方块
        for (int y = 0; y < TetrisGame.ROWS; y++) {
            boolean rowClearing = clearing && game.clearingRows.contains(y);
            for (int x = 0; x < TetrisGame.COLS; x++) {
                int t = game.grid[y][x];
                if (t < 0) continue;

                if (rowClearing) {
                    // 消行中的方块：快速缩小+淡出（粒子已接管视觉）
                    float k = Math.min(1f, game.clearTimer / 180f);
                    float shrink = k * cell * 0.48f;
                    int idx = Math.max(0, Math.min(BLOCK_HI.length - 1, t));
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(BLOCK_HI[idx]);
                    paint.setAlpha((int) (255 * (1 - k)));
                    canvas.drawRect(x * cell + shrink, y * cell + shrink,
                            x * cell + cell - shrink, y * cell + cell - shrink, paint);
                    paint.setAlpha(255);
                } else {
                    drawBlock(canvas, x * cell, y * cell, cell, t);
                }
            }
        }

        // 粒子层（画在方块之上）
        drawParticles(canvas);

        // 当前方块（不画落点提示）
        if (game.piece != null && game.mode != TetrisGame.MODE_OVER) {
            TetrisGame.Piece p = game.piece;

            for (int y = 0; y < p.n; y++) {
                for (int x = 0; x < p.n; x++) {
                    if (p.cells[y][x] == 0) continue;
                    int by = p.y + y;
                    int bx = p.x + x;
                    if (by < 0) continue;
                    drawBlock(canvas, bx * cell, by * cell, cell, p.type);
                }
            }
        }
    }

    /**
     * 在待消除的每一格位置生成一批碎片。
     * 碎片颜色取自该格方块的高光色，向外爆开并受重力下坠。
     */
    private void spawnExplosion() {
        particles.clear();
        java.util.Random rnd = new java.util.Random();


        for (int row : game.clearingRows) {
            for (int x = 0; x < TetrisGame.COLS; x++) {
                int t = game.grid[row][x];
                int color = 0xFFFFFFFF;
                if (t >= 0 && t < BLOCK_HI.length) color = BLOCK_HI[t];

                float cx = x * cell + cell * 0.5f;
                float cy = row * cell + cell * 0.5f;

                for (int i = 0; i < PARTICLES_PER_CELL; i++) {
                    Particle p = new Particle();
                    p.x = cx + (rnd.nextFloat() - 0.5f) * cell * 0.7f;
                    p.y = cy + (rnd.nextFloat() - 0.5f) * cell * 0.7f;

                    // 向外炸开：角度随机但带向上偏置，速度随距离变化
                    float ang = rnd.nextFloat() * (float) (Math.PI * 2);
                    float speed = cell * (3.0f + rnd.nextFloat() * 6.5f);
                    p.vx = (float) Math.cos(ang) * speed;
                    p.vy = (float) Math.sin(ang) * speed - cell * 2.6f;   // 初速上扬

                    p.size = cell * (0.14f + rnd.nextFloat() * 0.28f);
                    p.rot = rnd.nextFloat() * 360f;
                    p.rotV = (rnd.nextFloat() - 0.5f) * 900f;
                    p.color = color;
                    p.life = 1f;
                    p.decay = 0.75f + rnd.nextFloat() * 0.75f;   // 寿命约 0.65～1.3 秒

                    particles.add(p);
                }
            }
        }
        lastParticleTick = System.nanoTime();
    }

    /** 更新并绘制碎片 */
    private void drawParticles(Canvas canvas) {
        if (particles.isEmpty()) return;

        long now = System.nanoTime();
        float dt = (now - lastParticleTick) / 1_000_000_000f;
        lastParticleTick = now;
        if (dt > 0.05f) dt = 0.05f;      // 防止卡顿导致穿透

        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);

        float gravity = cell * 11f;      // 重力加速度（略小，碎片飘久一点）

        for (int i = particles.size() - 1; i >= 0; i--) {
            Particle p = particles.get(i);

            // 物理更新
            p.vy += gravity * dt;
            p.vx *= (1f - 1.1f * dt);    // 空气阻力
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.rot += p.rotV * dt;
            p.life -= p.decay * dt;

            if (p.life <= 0f) {
                particles.remove(i);
                continue;
            }

            // 绘制：旋转的小方块碎片
            int alpha = (int) (255 * Math.min(1f, p.life * 1.6f));
            paint.setColor(p.color);
            paint.setAlpha(alpha);

            canvas.save();
            canvas.rotate(p.rot, p.x, p.y);
            float half = p.size * (0.4f + p.life * 0.6f);

            // 外圈发光
            paint.setAlpha((int) (alpha * 0.35f));
            canvas.drawRect(p.x - half * 1.5f, p.y - half * 1.5f,
                    p.x + half * 1.5f, p.y + half * 1.5f, paint);
            // 实心碎片
            paint.setAlpha(alpha);
            canvas.drawRect(p.x - half, p.y - half, p.x + half, p.y + half, paint);
            canvas.restore();
        }

        paint.setAlpha(255);

        // 还有粒子存活就继续请求重绘
        if (!particles.isEmpty()) {
            postInvalidateOnAnimation();
        }
    }

    /**
     * 主色实心填充 + 顶部高光 + 细暗边，保证在深色棋盘上足够醒目。
     */
    private void drawBlock(Canvas canvas, float px, float py, float size, int type) {
        int idx = Math.max(0, Math.min(BLOCK_MAIN.length - 1, type));
        int mainColor = BLOCK_MAIN[idx];
        int hiColor = BLOCK_HI[idx];
        int dkColor = BLOCK_DK[idx];

        float gap = size > 14 ? 1.5f : 0.8f;
        float left = px + gap;
        float top = py + gap;
        float right = px + size - gap;
        float bottom = py + size - gap;

        // 主体：实心主色
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        paint.setColor(mainColor);
        canvas.drawRect(left, top, right, bottom, paint);

        // 顶部高光（明显的亮带，制造玻璃质感）
        float hiH = Math.max(2f, size * 0.22f);
        paint.setShader(new android.graphics.LinearGradient(
                left, top, left, top + hiH, hiColor, mainColor,
                android.graphics.Shader.TileMode.CLAMP));
        canvas.drawRect(left, top, right, top + hiH, paint);
        paint.setShader(null);

        // 外描边：亮色，让方块在深底上"发光"
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, size * 0.07f));
        paint.setColor(hiColor);
        paint.setAlpha(150);
        canvas.drawRect(left + 1, top + 1, right - 1, bottom - 1, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);

        // 底部暗边（少量）
        float dk = Math.max(1.5f, size * 0.10f);
        paint.setColor(dkColor);
        canvas.drawRect(left, bottom - dk, right, bottom, paint);
    }
}
