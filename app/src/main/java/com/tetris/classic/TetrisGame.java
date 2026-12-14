package com.tetris.classic;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 俄罗斯方块核心逻辑（纯 Java，无 Android UI 依赖）
 * 复古单色风格，速度由玩家手动选择
 */
public class TetrisGame {

    public static final int COLS = 10;
    public static final int ROWS = 20;
    public static final int MAX_SPEED = 15;
    public static final int QUEUE_SIZE = 4;

    public static final int MODE_IDLE = 0;
    public static final int MODE_PLAYING = 1;
    public static final int MODE_PAUSED = 2;
    public static final int MODE_OVER = 3;
    public static final int MODE_CLEARING = 4;

    /** 七种方块形状 */
    public static final String[] TYPES = {"I", "O", "T", "S", "Z", "J", "L"};

    private static final int[][][] SHAPES = {
            // I
            {{0, 0, 0, 0}, {1, 1, 1, 1}, {0, 0, 0, 0}, {0, 0, 0, 0}},
            // O
            {{1, 1}, {1, 1}},
            // T
            {{0, 1, 0}, {1, 1, 1}, {0, 0, 0}},
            // S
            {{0, 1, 1}, {1, 1, 0}, {0, 0, 0}},
            // Z
            {{1, 1, 0}, {0, 1, 1}, {0, 0, 0}},
            // J
            {{1, 0, 0}, {1, 1, 1}, {0, 0, 0}},
            // L
            {{0, 0, 1}, {1, 1, 1}, {0, 0, 0}}
    };

    private static final int[] SHAPE_SIZE = {4, 2, 3, 3, 3, 3, 3};

    /** 供预览视图直接读取的原始形状（不可变，勿修改） */
    public static final int[][][] SHAPE_LOCAL = SHAPES;
    public static final int[] SHAPE_SIZE_LOCAL = SHAPE_SIZE;

    /** SRS 踢墙表（JLSTZ），坐标 y 向上 */
    private static final int[][][] KICK_JLSTZ = {
            // 0>1
            {{0, 0}, {-1, 0}, {-1, 1}, {0, -2}, {-1, -2}},
            // 1>0
            {{0, 0}, {1, 0}, {1, -1}, {0, 2}, {1, 2}},
            // 1>2
            {{0, 0}, {1, 0}, {1, -1}, {0, 2}, {1, 2}},
            // 2>1
            {{0, 0}, {-1, 0}, {-1, 1}, {0, -2}, {-1, -2}},
            // 2>3
            {{0, 0}, {1, 0}, {1, 1}, {0, -2}, {1, -2}},
            // 3>2
            {{0, 0}, {-1, 0}, {-1, -1}, {0, 2}, {-1, 2}},
            // 3>0
            {{0, 0}, {-1, 0}, {-1, -1}, {0, 2}, {-1, 2}},
            // 0>3
            {{0, 0}, {1, 0}, {1, 1}, {0, -2}, {1, -2}}
    };

    /** SRS 踢墙表（I） */
    private static final int[][][] KICK_I = {
            {{0, 0}, {-2, 0}, {1, 0}, {-2, -1}, {1, 2}},
            {{0, 0}, {2, 0}, {-1, 0}, {2, 1}, {-1, -2}},
            {{0, 0}, {-1, 0}, {2, 0}, {-1, 2}, {2, -1}},
            {{0, 0}, {1, 0}, {-2, 0}, {1, -2}, {-2, 1}},
            {{0, 0}, {2, 0}, {-1, 0}, {2, 1}, {-1, -2}},
            {{0, 0}, {-2, 0}, {1, 0}, {-2, -1}, {1, 2}},
            {{0, 0}, {1, 0}, {-2, 0}, {1, -2}, {-2, 1}},
            {{0, 0}, {-1, 0}, {2, 0}, {-1, 2}, {2, -1}}
    };

    /** 棋盘：存方块类型索引，-1 为空 */
    public final int[][] grid = new int[ROWS][COLS];

    public TetrisGame() {
        // int 数组默认值是 0，而 0 是合法的 I 型方块索引，必须显式清空为 -1
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) {
                grid[y][x] = -1;
            }
        }
    }

    public Piece piece;
    public final List<Integer> queue = new ArrayList<>();
    public final List<Integer> bagPool = new ArrayList<>();

    public int score;
    public int lines;
    public int speed;       // 玩家选择的档位 1..15
    public int best;        // 历史最高分
    public int plays;       // 累计局数

    public int mode = MODE_IDLE;
    private int prevMode = MODE_PLAYING;

    public float dropTimer;
    public float lockTimer;
    public int lockResets;

    /** 正在消除的行（用于动画） */
    public final List<Integer> clearingRows = new ArrayList<>();
    public float clearTimer;

    public int combo = -1;

    /** 最近一次消行信息，供 UI 显示 */
    public int lastClearCount;
    public int lastGain;

    private final Random rnd = new Random();

    public interface Listener {
        void onLock();

        void onClear(int rows, int gain);

        void onGameOver();

        void onLevelUp();
    }

    private Listener listener;

    public void setListener(Listener l) {
        this.listener = l;
    }

    public static class Piece {
        public int type;      // 0..6
        public int[][] cells; // 当前旋转后的矩阵
        public int n;
        public int x;
        public int y;
        public int rot;

        Piece copy() {
            Piece p = new Piece();
            p.type = type;
            p.n = n;
            p.x = x;
            p.y = y;
            p.rot = rot;
            p.cells = new int[n][n];
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) p.cells[i][j] = cells[i][j];
            return p;
        }
    }

    // ─────────────────────────── 生命周期 ───────────────────────────

    public void reset() {
        for (int y = 0; y < ROWS; y++)
            for (int x = 0; x < COLS; x++) grid[y][x] = -1;

        queue.clear();
        bagPool.clear();
        piece = null;
        score = 0;
        lines = 0;
        combo = -1;
        dropTimer = 0;
        lockTimer = 0;
        lockResets = 0;
        clearingRows.clear();
        clearTimer = 0;
        lastClearCount = 0;
        lastGain = 0;

        ensureQueue();
        spawn();
        mode = MODE_PLAYING;

        plays++;
    }

    public void setMode(int m) {
        if (m == MODE_PAUSED && (mode == MODE_PLAYING || mode == MODE_CLEARING)) {
            prevMode = mode;
            mode = MODE_PAUSED;
        } else if (m == MODE_PLAYING && mode == MODE_PAUSED) {
            // 恢复到暂停前的状态；若之前正在消行动画，anim 已结束则回到 PLAYING
            int restored = prevMode;
            if (restored == MODE_CLEARING && clearingRows.isEmpty()) {
                restored = MODE_PLAYING;
            }
            if (restored != MODE_PLAYING && restored != MODE_CLEARING) {
                restored = MODE_PLAYING;
            }
            mode = restored;
        }
    }

    public boolean isPlaying() {
        return mode == MODE_PLAYING;
    }

    // ─────────────────────────── 随机 & 生成 ───────────────────────────

    private void ensureQueue() {
        while (queue.size() < QUEUE_SIZE) {
            queue.add(nextFromBag());
        }
    }

    private int nextFromBag() {
        if (bagPool.isEmpty()) {
            // 7-bag：一轮内七种各出现一次
            for (int i = 0; i < 7; i++) bagPool.add(i);
            Collections.shuffle(bagPool, rnd);
        }
        return bagPool.remove(bagPool.size() - 1);
    }

    private Piece makePiece(int type) {
        Piece p = new Piece();
        p.type = type;
        p.n = SHAPE_SIZE[type];
        p.cells = new int[p.n][p.n];
        for (int i = 0; i < p.n; i++)
            for (int j = 0; j < p.n; j++) p.cells[i][j] = SHAPES[type][i][j];
        p.x = (COLS - p.n) / 2;
        p.y = (type == 1) ? 0 : -1;   // O 型从 0 行开始，其余 -1 让方块上沿对齐
        p.rot = 0;
        return p;
    }

    public boolean spawn() {
        ensureQueue();
        piece = makePiece(queue.remove(0));
        dropTimer = 0;
        lockTimer = 0;
        lockResets = 0;
        ensureQueue();

        // 生成位置若已被占据（顶部堆满）则游戏结束
        if (collides(piece, piece.x, piece.y)) {
            gameOver();
            return false;
        }
        return true;
    }

    // ─────────────────────────── 碰撞 & 速度 ───────────────────────────

    public boolean collides(Piece p, int gx, int gy) {
        return collides(p, gx, gy, p.cells);
    }

    private boolean collides(Piece p, int gx, int gy, int[][] cells) {
        for (int y = 0; y < p.n; y++) {
            for (int x = 0; x < p.n; x++) {
                if (cells[y][x] == 0) continue;
                int bx = gx + x;
                int by = gy + y;
                if (bx < 0 || bx >= COLS || by >= ROWS) return true;
                if (by < 0) continue;
                if (grid[by][bx] >= 0) return true;
            }
        }
        return false;
    }

    /** 由速度档位换算下落间隔（毫秒）。1 档约 1000ms，15 档约 85ms */
    public int dropIntervalMs() {
        int s = Math.max(1, Math.min(MAX_SPEED, speed));
        return (int) Math.round(1000 * Math.pow(0.836, s - 1));
    }

    public int ghostY() {
        if (piece == null) return 0;
        int gy = piece.y;
        while (!collides(piece, piece.x, gy + 1)) gy++;
        return gy;
    }

    // ─────────────────────────── 操作 ───────────────────────────

    public boolean moveLeft() {
        return move(-1, 0);
    }

    public boolean moveRight() {
        return move(1, 0);
    }

    private boolean move(int dx, int dy) {
        if (mode != MODE_PLAYING || piece == null) return false;
        if (!collides(piece, piece.x + dx, piece.y + dy)) {
            piece.x += dx;
            piece.y += dy;
            if (dx != 0 && lockResets < 15) {
                lockTimer = 0;
                lockResets++;
            }
            if (dy > 0) {
                lockTimer = 0;
                lockResets = 0;
            }
            return true;
        }
        return false;
    }

    /** 快速下落中（按住下键时开启） */
    public boolean fastDropping;

    public boolean softDrop() {
        if (mode != MODE_PLAYING || piece == null) return false;
        if (move(0, 1)) {
            addScore(Math.max(1, Math.round(speed / 4f)));
            return true;
        } else {
            lockTimer = 999;
            return false;
        }
    }

    /**
     * 快速下落到底：连续下移直到触底，然后立即锁定。
     * 每下移一格给少量加分，奖励比一格一格慢慢降更高。
     * 返回是否真的发生了下落（游戏未进行时返回 false）。
     */
    public boolean softDropToBottom() {
        if (mode != MODE_PLAYING || piece == null) return false;

        int dropped = 0;
        while (move(0, 1)) {
            dropped++;
            if (dropped > ROWS + 4) break;   // 保险丝，避免异常情况死循环
        }

        if (dropped > 0) {
            // 每格至少 1 分，速度档位提供额外倍率（1 档 1 分/格，15 档约 3 分/格）
            int perCell = Math.max(1, Math.round(speed / 5f));
            addScore(dropped * perCell);
        }
        lockTimer = 999;
        lockPiece();
        return true;
    }

    /** 旋转，dir=1 顺时针，-1 逆时针 */
    public void rotate(int dir) {
        if (mode != MODE_PLAYING || piece == null) return;
        if (piece.type == 1) return;   // O 型不旋转

        int[][] nm = rotateMatrix(piece.cells, dir);
        int from = piece.rot;
        int to = (piece.rot + (dir > 0 ? 1 : 3)) % 4;

        int premul = 0;
        if (from == 1 && to == 2) premul = 2;
        else if (from == 2 && to == 1) premul = 3;
        else if (from == 2 && to == 3) premul = 4;
        else if (from == 3 && to == 2) premul = 5;
        else if (from == 3 && to == 0) premul = 6;
        else if (from == 0 && to == 3) premul = 7;

        int[][][] table = (piece.type == 0) ? KICK_I : KICK_JLSTZ;
        int[][] kicks = table[premul];

        for (int i = 0; i < kicks.length; i++) {
            int nx = piece.x + kicks[i][0];
            int ny = piece.y - kicks[i][1];   // 屏幕 y 向下，取反
            if (!collides(piece, nx, ny, nm)) {
                piece.cells = nm;
                piece.x = nx;
                piece.y = ny;
                piece.rot = to;
                if (lockResets < 15) {
                    lockTimer = 0;
                    lockResets++;
                }
                return;
            }
        }
    }

    private int[][] rotateMatrix(int[][] m, int dir) {
        int n = m.length;
        int[][] out = new int[n][n];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++)
                out[y][x] = (dir > 0) ? m[n - 1 - x][y] : m[x][n - 1 - y];
        return out;
    }

    public void hardDrop() {
        if (mode != MODE_PLAYING || piece == null) return;
        int gy = ghostY();
        int dropped = gy - piece.y;
        addScore(dropped * Math.max(1, Math.round(speed / 4f)));
        piece.y = gy;
        lockPiece();
    }

    // ─────────────────────────── 锁定 & 消行 ───────────────────────────

    public void lockPiece() {
        if (piece == null) return;
        Piece p = piece;
        for (int y = 0; y < p.n; y++) {
            for (int x = 0; x < p.n; x++) {
                if (p.cells[y][x] == 0) continue;
                int by = p.y + y;
                int bx = p.x + x;
                if (by >= 0 && by < ROWS && bx >= 0 && bx < COLS) {
                    grid[by][bx] = p.type;
                }
            }
        }
        piece = null;
        if (listener != null) listener.onLock();

        clearingRows.clear();
        for (int y = 0; y < ROWS; y++) {
            boolean full = true;
            for (int x = 0; x < COLS; x++) {
                if (grid[y][x] < 0) {
                    full = false;
                    break;
                }
            }
            if (full) clearingRows.add(y);
        }

        if (!clearingRows.isEmpty()) {
            clearTimer = 0;
            mode = MODE_CLEARING;
            lastClearCount = clearingRows.size();
        } else {
            combo = -1;
            spawn();
        }
    }

    /** 消行动画结束后调用，真正移除行并计分 */
    public void finishClear() {
        int n = clearingRows.size();
        if (n == 0) {
            mode = MODE_PLAYING;
            return;
        }

        // 生成新棋盘：未被消除的行保持相对顺序自上而下排列，
        // 消除几行就在顶部补几个空行——等价于下方方块整体下移。
        // 必须写到新数组再拷回，避免行引用别名导致数据互相覆盖。
        int[][] next = new int[ROWS][COLS];
        for (int y = 0; y < ROWS; y++) {
            for (int x = 0; x < COLS; x++) next[y][x] = -1;
        }
        int writeRow = n;                       // 顶部留 n 个空行
        for (int y = 0; y < ROWS; y++) {
            if (clearingRows.contains(y)) continue;
            if (writeRow < ROWS) {
                System.arraycopy(grid[y], 0, next[writeRow], 0, COLS);
                writeRow++;
            }
        }
        for (int y = 0; y < ROWS; y++) {
            System.arraycopy(next[y], 0, grid[y], 0, COLS);
        }

        int[] base = {0, 100, 300, 500, 800};
        int raw = (n < base.length) ? base[n] : 0;

        // 速度越高，同样消行拿分越多：1档 ×1.0，15档 ×2.4
        float mult = 1f + (speed - 1) * 0.1f;
        int gain = Math.round(raw * mult);

        combo++;
        if (combo > 0) gain += Math.round(50 * combo * mult);

        addScore(gain);
        lastGain = gain;
        lines += n;

        clearingRows.clear();
        mode = MODE_PLAYING;
        if (listener != null) listener.onClear(n, gain);
        if (spawn()) {
            // ok
        }
    }

    /**
     * 加分。best 是「历史最高分」，只在本局结算或存档时通过
     * commitBest() 更新，不跟着当前分实时变化。
     */
    private void addScore(int delta) {
        if (delta <= 0) return;
        score += delta;
    }

    /**
     * 把本局得分计入历史最高分（仅当刷新纪录时）。
     * 游戏结束和中途存档都会调用，保证退出不丢纪录。
     */
    public void commitBest() {
        if (score > best) best = score;
    }

    private void gameOver() {
        mode = MODE_OVER;
        commitBest();
        if (listener != null) listener.onGameOver();
    }

    // ─────────────────────────── 主循环推进 ───────────────────────────

    /** 每帧调用，dtMs 为距上一帧的毫秒数 */
    public void update(float dtMs) {
        if (mode == MODE_PLAYING && piece != null) {
            dropTimer += dtMs;
            if (dropTimer >= dropIntervalMs()) {
                dropTimer = 0;
                if (!collides(piece, piece.x, piece.y + 1)) {
                    piece.y++;
                    lockTimer = 0;
                }
            }

            if (collides(piece, piece.x, piece.y + 1)) {
                lockTimer += dtMs;
                if (lockTimer >= 500) {
                    lockPiece();
                }
            } else {
                lockTimer = 0;
            }
        } else if (mode == MODE_CLEARING) {
            clearTimer += dtMs;
            if (clearTimer >= 180) {
                finishClear();
            }
        }
    }

    // ─────────────────────────── 最高分持久化 ───────────────────────────

    private static final String PREF = "tetris_prefs";

    public void loadPrefs(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        best = sp.getInt("best", 0);
        plays = sp.getInt("plays", 0);
        speed = Math.max(1, Math.min(MAX_SPEED, sp.getInt("speed", 1)));
        boolean sfx = sp.getBoolean("sfx", true);
        boolean haptic = sp.getBoolean("haptic", true);
        SoundManager.get().setSfxEnabled(sfx);
        SoundManager.get().setHapticEnabled(haptic);
    }

    public void savePrefs(Context ctx) {
        commitBest();   // 存档前结算，中途退出也能保住纪录
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        sp.edit()
                .putInt("best", best)
                .putInt("plays", plays)
                .putInt("speed", speed)
                .putBoolean("sfx", SoundManager.get().isSfxEnabled())
                .putBoolean("haptic", SoundManager.get().isHapticEnabled())
                .commit();
    }
}
