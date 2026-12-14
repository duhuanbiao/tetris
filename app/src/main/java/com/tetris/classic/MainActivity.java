package com.tetris.classic;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * 主界面：复古单色俄罗斯方块
 */
public class MainActivity extends Activity implements TetrisGame.Listener {

    private TetrisGame game;
    private BoardView boardView;
    private NextView nextView;

    private TextView scoreText;
    private TextView lineText;
    private TextView gamesText;
    private TextView bestText;
    private TextView speedPillText;

    private View pauseOverlay;
    private TextView overlayTitle;
    private TextView overlayBig;
    private TextView overlaySub;
    private TextView overlayBtn;
    private TextView overlayHint;
    private LinearLayout speedPanel;
    private SeekBar speedSeek;
    private TextView speedSeekNum;

    private ImageButton sfxBtn;
    private ImageButton hapticBtn;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private long lastFrameNs;
    private boolean running;

    /** 本局开始前的历史最高分，用于判断是否刷新纪录 */
    private int lastBestBeforeGame;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_main);
        applyFullscreenLayout();
        hideSystemBars();

        SoundManager.get().init(this);

        game = new TetrisGame();
        game.loadPrefs(this);
        game.setListener(this);
        // 初始同步，避免首局误判为破纪录
        lastBestBeforeGame = game.best;

        bindViews();
        setupControls();
        setupOverlays();

        boardView.setGame(game);
        nextView.setGame(game);

        // 初始为启动页状态
        showStartOverlay();

        updateHud();
        syncSpeedUi();
    }

    private void showStartOverlay() {
        overlayTitle.setText("TETRIS");
        overlayBig.setVisibility(View.GONE);
        overlaySub.setText("俄罗斯方块 · 经典街机");
        overlayBtn.setText("开始游戏");
        speedPanel.setVisibility(View.VISIBLE);
        overlayHint.setText(R.string.hint_controls);
        pauseOverlay.setVisibility(View.VISIBLE);
        syncSpeedUi();
    }

    /**
     * 隐藏系统状态栏与导航栏，进入沉浸式全屏。
     * 从屏幕边缘上滑可呼出系统栏，短暂停留后自动隐藏。
     */
    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /** 让内容延伸到刘海与导航栏区域，部分 ROM 需要显式声明 */
    private void applyFullscreenLayout() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // 用户从边缘滑出导航栏后，重新获得焦点时再次隐藏
        if (hasFocus) hideSystemBars();
    }

    private void bindViews() {
        boardView = findViewById(R.id.boardView);
        nextView = findViewById(R.id.nextView);

        scoreText = findViewById(R.id.scoreText);
        lineText = findViewById(R.id.lineText);
        gamesText = findViewById(R.id.gamesText);
        bestText = findViewById(R.id.bestText);
        speedPillText = findViewById(R.id.speedPillText);

        pauseOverlay = findViewById(R.id.pauseOverlay);
        overlayTitle = findViewById(R.id.overlayTitle);
        overlayBig = findViewById(R.id.overlayBig);
        overlaySub = findViewById(R.id.overlaySub);
        overlayBtn = findViewById(R.id.overlayBtn);
        overlayHint = findViewById(R.id.overlayHint);
        speedPanel = findViewById(R.id.speedPanel);
        speedSeek = findViewById(R.id.speedSeek);
        speedSeekNum = findViewById(R.id.speedSeekNum);

        sfxBtn = findViewById(R.id.sfxBtn);
        hapticBtn = findViewById(R.id.hapticBtn);
    }

    private void setupControls() {
        // 图标着色：只给图标上色，不影响按键背景
        tintIcon(R.id.btnLeft, R.color.ink_soft);
        tintIcon(R.id.btnRight, R.color.ink_soft);
        tintIcon(R.id.btnRotate, R.color.ink_soft);
        tintIcon(R.id.btnDown, R.color.ink_soft);
        tintIcon(R.id.pauseBtn, R.color.ink_soft);
        tintIcon(R.id.sfxBtn, R.color.ink_soft);
        tintIcon(R.id.hapticBtn, R.color.ink_soft);

        // 方向 / 旋转 / 硬降
        bindHoldRepeat(findViewById(R.id.btnLeft), new Runnable() {
            @Override
            public void run() {
                if (game.moveLeft()) SoundManager.get().playMove();
                boardView.invalidate();
            }
        });

        bindHoldRepeat(findViewById(R.id.btnRight), new Runnable() {
            @Override
            public void run() {
                if (game.moveRight()) SoundManager.get().playMove();
                boardView.invalidate();
            }
        });

        bindTap(findViewById(R.id.btnRotate), new Runnable() {
            @Override
            public void run() {
                game.rotate(1);
                SoundManager.get().playRotate();
                boardView.invalidate();
                nextView.invalidate();
                checkOver();
            }
        });

        // 向下键：单点软降一格，长按连续下落
        // 向下键：按下即快速冲到底（等同快速下落），不是一格一格挪
        bindTap(findViewById(R.id.btnDown), new Runnable() {
            @Override
            public void run() {
                if (game.softDropToBottom()) {
                    SoundManager.get().playHardDrop();
                    boardView.invalidate();
                    nextView.invalidate();
                    updateHud();
                    checkOver();
                }
            }
        });

        // 暂停
        findViewById(R.id.pauseBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePause();
            }
        });

        // 音效 / 震动
        sfxBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = !SoundManager.get().isSfxEnabled();
                SoundManager.get().setSfxEnabled(on);
                updateToggleUi();
                if (on) SoundManager.get().playRotate();
                game.savePrefs(MainActivity.this);
            }
        });

        hapticBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = !SoundManager.get().isHapticEnabled();
                SoundManager.get().setHapticEnabled(on);
                updateToggleUi();
                if (on) SoundManager.get().playLand();
                game.savePrefs(MainActivity.this);
            }
        });

        // 速度按钮（点击循环调节）
        findViewById(R.id.speedBtn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                game.speed = game.speed >= TetrisGame.MAX_SPEED ? 1 : game.speed + 1;
                syncSpeedUi();
                SoundManager.get().playTick();
                game.savePrefs(MainActivity.this);
                v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(70)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                findViewById(R.id.speedBtn).animate()
                                        .scaleX(1f).scaleY(1f).setDuration(90).start();
                            }
                        }).start();
            }
        });

        // 棋盘手势：点击旋转，左右滑动移动，下滑加速
        boardView.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY, lastX;
            boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = lastX = e.getX();
                        downY = e.getY();
                        dragged = false;
                        return true;

                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getX() - lastX;
                        float threshold = boardView.getWidth() / (float) TetrisGame.COLS * 0.8f;
                        if (Math.abs(dx) >= threshold) {
                            int steps = (int) (dx / threshold);
                            for (int i = 0; i < Math.abs(steps); i++) {
                                if (steps > 0) game.moveRight();
                                else game.moveLeft();
                            }
                            SoundManager.get().playMove();
                            lastX += steps * threshold;
                            dragged = true;
                            boardView.invalidate();
                        }
                        if (e.getY() - downY > boardView.getHeight() / (float) TetrisGame.ROWS * 1.2f) {
                            game.softDrop();
                            boardView.invalidate();
                            updateHud();
                            dragged = true;
                            downY = e.getY();
                        }
                        return true;
                    }

                    case MotionEvent.ACTION_UP:
                        if (!dragged) {
                            game.rotate(1);
                            SoundManager.get().playRotate();
                            boardView.invalidate();
                            nextView.invalidate();
                        }
                        return true;
                }
                return false;
            }
        });
    }

    /**
     * 单次点击键（旋转）：按下即有视觉反馈，松手才执行，
     * 避免误触后无法取消。
     */
    /**
     * 按下时缩小并轻微下沉，松开时回弹。
     * 用 ViewPropertyAnimator，不干扰背景 selector 的颜色变化。
     */
    private void playPressAnim(View v, boolean down) {
        v.animate().cancel();
        if (down) {
            v.animate()
                    .scaleX(0.93f).scaleY(0.93f)
                    .translationY(dp(2))
                    .setDuration(70)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } else {
            v.animate()
                    .scaleX(1f).scaleY(1f)
                    .translationY(0f)
                    .setDuration(120)
                    .setInterpolator(new OvershootInterpolator(1.6f))
                    .start();
        }
    }

    /** dp 转 px */
    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private void bindTap(final View btn, final Runnable action) {
        btn.setOnTouchListener(new View.OnTouchListener() {
            boolean fired;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        fired = false;
                        v.setPressed(true);
                        playPressAnim(v, true);
                        return true;

                    case MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        playPressAnim(v, false);
                        if (!fired && isGameplayActive()) {
                            fired = true;
                            action.run();
                        }
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        playPressAnim(v, false);
                        return true;
                }
                return true;
            }
        });
    }

    /**
     * 支持长按连发的按钮。
     * 自行处理触摸事件：按下立即响应，随后按固定间隔重复，松开即停。
     */
    private void bindHoldRepeat(View btn, final Runnable action) {
        btn.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (!isGameplayActive()) return true;
                        v.setPressed(true);
                        playPressAnim(v, true);
                        startRepeat(action);
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        stopRepeat();
                        v.setPressed(false);
                        playPressAnim(v, false);
                        return true;
                }
                return true;
            }
        });
    }

    private Runnable repeatRunnable;

    /** 首次重复延迟（ms）。按下立即执行一次，之后等这么久开始连发 */
    private static final long REPEAT_DELAY = 140;
    /** 连发间隔（ms） */
    private static final long REPEAT_INTERVAL = 52;

    private void startRepeat(final Runnable action) {
        stopRepeat();
        repeatRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isGameplayActive()) {
                    stopRepeat();
                    return;
                }
                action.run();
                ui.postDelayed(this, REPEAT_INTERVAL);
            }
        };
        // 先响应一次，再进入连发
        action.run();
        ui.postDelayed(repeatRunnable, REPEAT_DELAY);
    }

    private boolean isGameplayActive() {
        return game.mode == TetrisGame.MODE_PLAYING
                || game.mode == TetrisGame.MODE_CLEARING;
    }

    private void stopRepeat() {
        if (repeatRunnable != null) {
            ui.removeCallbacks(repeatRunnable);
            repeatRunnable = null;
        }
    }

    private void setupOverlays() {
        overlayBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (game.mode == TetrisGame.MODE_PAUSED) {
                    resume();
                } else {
                    startGame();
                }
            }
        });

        speedSeek.setMax(TetrisGame.MAX_SPEED - 1);
        speedSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                game.speed = progress + 1;
                speedSeekNum.setText(game.speed + " / " + TetrisGame.MAX_SPEED);
                speedPillText.setText(String.valueOf(game.speed));
                if (fromUser) {
                    SoundManager.get().playTick();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                game.savePrefs(MainActivity.this);
            }
        });

        updateToggleUi();
    }

    /** 只给 ImageButton 的图标上色，不影响背景 */
    private void tintIcon(int viewId, int colorRes) {
        View v = findViewById(viewId);
        if (!(v instanceof ImageButton)) return;
        ImageButton ib = (ImageButton) v;
        android.graphics.drawable.Drawable d = ib.getDrawable();
        if (d == null) return;
        int color = getResources().getColor(colorRes);
        d = d.mutate();
        d.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN);
        ib.setImageDrawable(d);
    }

    private void updateToggleUi() {
        sfxBtn.setAlpha(SoundManager.get().isSfxEnabled() ? 1f : 0.35f);
        hapticBtn.setAlpha(SoundManager.get().isHapticEnabled() ? 1f : 0.35f);
    }

    private void syncSpeedUi() {
        speedPillText.setText(String.valueOf(game.speed));
        speedSeek.setProgress(game.speed - 1);
        speedSeekNum.setText(game.speed + " / " + TetrisGame.MAX_SPEED);
    }

    // ─────────────────── 游戏流程 ───────────────────

    private void startGame() {
        // 记录开局前的纪录，用于结束时判断是否刷新
        lastBestBeforeGame = game.best;
        game.reset();
        game.savePrefs(this);
        SoundManager.get().playStart();
        pauseOverlay.setVisibility(View.GONE);
        updateHud();
        boardView.invalidate();
        nextView.invalidate();
        startLoop();
    }

    /** 操作后检查是否游戏结束；循环已停时兜底弹出结束界面 */
    private void checkOver() {
        if (game.mode == TetrisGame.MODE_OVER) {
            stopLoop();
            showGameOverOverlay();
        }
    }

    private void togglePause() {
        if (game.mode == TetrisGame.MODE_PLAYING || game.mode == TetrisGame.MODE_CLEARING) {
            game.setMode(TetrisGame.MODE_PAUSED);
            showPauseOverlay();
        } else if (game.mode == TetrisGame.MODE_PAUSED) {
            resume();
        }
    }

    private void resume() {
        game.setMode(TetrisGame.MODE_PLAYING);
        pauseOverlay.setVisibility(View.GONE);
        startLoop();
    }

    private void showPauseOverlay() {
        overlayTitle.setText("PAUSED");
        overlayBig.setVisibility(View.GONE);
        overlaySub.setText("游戏已暂停");
        overlayBtn.setText("继续游戏");
        speedPanel.setVisibility(View.GONE);
        overlayHint.setText("当前 " + fmt(game.score) + " 分 · 速度 " + game.speed + " 档");
        pauseOverlay.setVisibility(View.VISIBLE);
    }

    private void showGameOverOverlay() {
        overlayTitle.setText("GAME OVER");
        overlayBig.setVisibility(View.VISIBLE);
        overlayBig.setText(fmt(game.score));
        overlaySub.setText("清理 " + game.lines + " 行 · 速度 " + game.speed + " 档");
        overlayBtn.setText("再来一局");
        speedPanel.setVisibility(View.VISIBLE);

        // best 在 gameOver() 里已被更新成新分数，所以要用“本局是否为历史新高”来判断
        // 用 playing 中的 live 最高分对比：分数严格大于上一次记录才算新纪录
        boolean newBest = game.score > lastBestBeforeGame && game.score > 0;
        overlayHint.setText((newBest ? "新纪录！" : "") + "历史最高 " + fmt(game.best));

        syncSpeedUi();
        pauseOverlay.setVisibility(View.VISIBLE);
    }

    // ─────────────────── 渲染循环 ───────────────────

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!running) return;

            long now = System.nanoTime();
            float dtMs = (now - lastFrameNs) / 1_000_000f;
            lastFrameNs = now;
            if (dtMs > 80) dtMs = 80;

            int prevMode = game.mode;
            int prevLines = game.lines;
            game.update(dtMs);

            boardView.invalidate();
            if (game.mode != prevMode || game.lines != prevLines) {
                nextView.invalidate();
                updateHud();
            }

            // 游戏结束：由按钮回调（hardDrop → lockPiece → spawn）触发时，
            // 游戏结束时同步刷新界面
            if (game.mode == TetrisGame.MODE_OVER) {
                boardView.invalidate();
                nextView.invalidate();
                updateHud();
                if (running) {
                    running = false;
                    showGameOverOverlay();
                }
                return;
            }

            if (game.mode == TetrisGame.MODE_PAUSED) {
                running = false;
                return;
            }

            boardView.postOnAnimation(this);
        }
    };

    private void startLoop() {
        if (running) return;
        running = true;
        lastFrameNs = System.nanoTime();
        boardView.postOnAnimation(frame);
    }

    private void stopLoop() {
        running = false;
        ui.removeCallbacks(frame);
    }

    private void updateHud() {
        scoreText.setText(fmt(game.score));
        lineText.setText(String.valueOf(game.lines));
        gamesText.setText(String.valueOf(game.plays));
        int live = Math.max(game.best, game.score);
        bestText.setText(fmt(live));
        speedPillText.setText(String.valueOf(game.speed));
    }

    private static String fmt(int v) {
        return String.format("%,d", v);
    }

    // ─────────────────── TetrisGame.Listener ───────────────────

    @Override
    public void onLock() {
        SoundManager.get().playLand();
    }

    @Override
    public void onClear(int rows, int gain) {
        SoundManager.get().playClear(rows);
        // 即时落盘：消行是最高分的主要增长点，避免异常退出丢分
        if (game != null) game.savePrefs(this);
    }

    @Override
    public void onGameOver() {
        SoundManager.get().playGameOver();
        game.savePrefs(this);
    }

    @Override
    public void onLevelUp() {
        SoundManager.get().playLevelUp();
    }

    // ─────────────────── 生命周期 ───────────────────

    @Override
    protected void onPause() {
        super.onPause();
        stopLoop();
        if (game == null) return;
        if (game.mode == TetrisGame.MODE_PLAYING || game.mode == TetrisGame.MODE_CLEARING) {
            game.setMode(TetrisGame.MODE_PAUSED);
            showPauseOverlay();
        }
        game.savePrefs(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateToggleUi();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopLoop();
        if (game != null) game.savePrefs(this);
    }
}
