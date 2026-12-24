package com.lgz.mwishell;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Outline;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Hosts the pulldown action area (1.1.0).
 *
 * <p>Layout: a light lavender action panel sits behind the page layer
 * ({@code R.id.web_container}, which holds the WebView and the loading / error
 * overlays). Normally the page covers the panel completely. When the page is at
 * its top ({@link #setAtTop(boolean)} reported by the runtime's own scroll
 * probe) and the user keeps pulling down, the page layer follows the finger
 * (with damping) and is translated downward; the panel is uncovered above it.
 * The page top edge gets a 24dp rounded clip and buttons fade in while the
 * panel is revealed. Releasing beyond the 72dp pull threshold snaps the page to
 * the fully open gap (which already includes the top safe area); releasing
 * earlier snaps back. Nothing reloads automatically.</p>
 *
 * <p>While open, touches on the page area are intercepted (the WebView never
 * receives them). Tapping the page, swiping up, tapping blank panel space or
 * pressing Back collapses the panel first. A closed pull can only start when
 * the page is at its top and ACTION_DOWN lands inside the configurable
 * top-edge trigger zone (full width, measured from this container's y=0, i.e.
 * the top of the game page below the top safe area). Touches starting below
 * that zone are never intercepted, so normal WebView scrolling is untouched.</p>
 */
public final class PulldownContainer extends FrameLayout {

    /** Pull distance (page translation) after which releasing snaps open. */
    private static final float THRESHOLD_DP = 72f;
    /** Finger-follow damping while dragging the page downward. */
    private static final float DRAG_DAMPING = 0.8f;
    /** Stronger damping once the drag has reached the fully open translation. */
    private static final float OVER_OPEN_DAMPING = 0.25f;
    private static final float MAX_OVER_PULL_DP = 24f;
    private static final long SETTLE_DURATION_MS = 190L;
    /** Default pull-down trigger zone height at the top of the game page. */
    private static final float DEFAULT_TRIGGER_ZONE_DP = 96f;

    private enum State { CLOSED, PULLING, OPENING, OPEN, CLOSING }

    private View page;
    private View panel;
    private View actions;
    private View hint;

    private final float density;
    private final float thresholdPx;
    private final float touchSlop;
    private final float cornerRadiusPx;
    private final float maxOverPullPx;

    private float openTranslatePx;
    /** Full-width trigger band height measured from this container's top. */
    private float triggerZoneHeightPx;
    private boolean atTop;
    private State state = State.CLOSED;
    private boolean rounded;

    private float downX;
    private float downY;
    private float dragStartY;
    /** Whether the current gesture's ACTION_DOWN was inside the trigger zone. */
    private boolean downInTriggerZone;
    private boolean openTouch;
    private boolean settlingTouch;

    private ValueAnimator animator;

    public PulldownContainer(Context context) {
        this(context, null);
    }

    public PulldownContainer(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public PulldownContainer(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        thresholdPx = THRESHOLD_DP * density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        cornerRadiusPx = 24f * density;
        maxOverPullPx = MAX_OVER_PULL_DP * density;
        triggerZoneHeightPx = DEFAULT_TRIGGER_ZONE_DP * density;
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        page = findViewById(R.id.web_container);
        panel = findViewById(R.id.pulldown_panel);
        actions = findViewById(R.id.pulldown_actions);
        hint = findViewById(R.id.pulldown_hint);
        if (page != null) {
            // Outline with rounded TOP corners only: the bottom corners are
            // placed below the view bounds so they never clip page content.
            page.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    int w = view.getWidth();
                    int h = view.getHeight();
                    if (w <= 0 || h <= 0) {
                        return;
                    }
                    if (rounded) {
                        outline.setRoundRect(0, 0, w,
                                h + (int) Math.ceil(cornerRadiusPx), cornerRadiusPx);
                    } else {
                        outline.setRect(0, 0, w, h);
                    }
                }
            });
            page.setClipToOutline(false);
        }
        if (actions != null) {
            actions.setAlpha(0f);
        }
        if (hint != null) {
            hint.setAlpha(0f);
            hint.setVisibility(INVISIBLE);
        }
    }

    // ------------------------------------------------------------------ state API

    /** Called from the runtime scroll probe (top frame only). */
    public void setAtTop(boolean value) {
        atTop = value;
    }

    public boolean isAtTop() {
        return atTop;
    }

    /**
     * Sets the height of the full-width pull-down trigger zone. It is measured
     * from the top of this container (the top of the game page, below the top
     * safe area). Only a downward drag that starts inside this band while the
     * page is at its top may open the action area.
     */
    public void setTriggerZoneHeightPx(float px) {
        triggerZoneHeightPx = Math.max(0f, px);
    }

    public void setTriggerZoneHeightDp(int dp) {
        setTriggerZoneHeightPx(dp * density);
    }

    public float getTriggerZoneHeightPx() {
        return triggerZoneHeightPx;
    }

    /** True while the action panel is open, opening, closing or being dragged. */
    public boolean isExpanded() {
        return state != State.CLOSED;
    }

    /** True when the panel is open (or settling open) - used for Back handling. */
    public boolean isOpen() {
        return state == State.OPEN || state == State.OPENING;
    }

    /**
     * Sets the page translation at which the panel is fully open. This is
     * {@code max(164 - S, 116)dp}: the open total gap is always
     * {@code max(164, S + 116)dp}, including the safe area S. Also used as the
     * panel height so it is uncovered exactly as the page moves down.
     */
    public void setOpenTranslatePx(float px) {
        float value = Math.max(0f, px);
        openTranslatePx = value;
        if (panel != null) {
            ViewGroup.LayoutParams lp = panel.getLayoutParams();
            int height = Math.round(value);
            if (lp != null && lp.height != height) {
                lp.height = height;
                panel.setLayoutParams(lp);
            }
        }
        if (state == State.OPEN && page != null) {
            applyTranslation(openTranslatePx);
        }
    }

    /** Collapses the action area from any state. No-op when already closed. */
    public void collapse() {
        if (page == null || state == State.CLOSED) {
            return;
        }
        if (state == State.CLOSING) {
            return;
        }
        if (page.getTranslationY() <= 0.5f) {
            cancelAnimator();
            state = State.CLOSING;
            applyTranslation(0f);
            completeSettle(State.CLOSED);
            return;
        }
        animateTo(0f, State.CLOSED);
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = ev.getX();
            downY = ev.getY();
            downInTriggerZone = downY <= triggerZoneHeightPx;
            settlingTouch = state == State.OPENING || state == State.CLOSING;
            openTouch = (state == State.OPEN || state == State.OPENING)
                    && isInPageArea(downY);
            if (settlingTouch) {
                // Swallow touches while snapping; never let them reach the page.
                return true;
            }
            return openTouch;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            final float x = ev.getX();
            final float y = ev.getY();
            if (state == State.CLOSED) {
                // 1.1.4: only a gesture whose ACTION_DOWN landed inside the
                // top-edge trigger zone may start a pull; outside the band the
                // WebView keeps normal scrolling / taps.
                if (atTop && downInTriggerZone) {
                    float dy = y - downY;
                    float dx = x - downX;
                    if (dy > touchSlop && dy > Math.abs(dx) * 1.2f) {
                        beginPull(y);
                        return true;
                    }
                }
                return false;
            }
            if (state == State.OPEN) {
                // Touch started in the action panel: an upward swipe collapses.
                if (y - downY < -touchSlop) {
                    collapse();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                downInTriggerZone = downY <= triggerZoneHeightPx;
                openTouch = (state == State.OPEN || state == State.OPENING)
                        && isInPageArea(downY);
                return true;
            case MotionEvent.ACTION_MOVE: {
                final float y = ev.getY();
                if (state == State.PULLING) {
                    dragTo(y);
                    return true;
                }
                if (state == State.OPEN && !settlingTouch) {
                    if (y - downY < -touchSlop) {
                        collapse();
                    }
                    return true;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (state == State.PULLING) {
                    finishPull();
                    return true;
                }
                if (state == State.OPEN && openTouch && !settlingTouch) {
                    // Tap on the page area while open: consume and collapse.
                    collapse();
                    return true;
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (state == State.PULLING) {
                    collapse();
                }
                return true;
            default:
                return true;
        }
    }

    private boolean isInPageArea(float y) {
        return page != null && y >= page.getTranslationY();
    }

    // ------------------------------------------------------------------ drag / settle

    private void beginPull(float y) {
        cancelAnimator();
        state = State.PULLING;
        settlingTouch = false;
        // Displacement is measured from the moment the gesture is recognised so
        // catching the gesture mid-flick never jumps the page.
        dragStartY = y - touchSlop;
        if (hint != null) {
            hint.setVisibility(VISIBLE);
            hint.setAlpha(0f);
        }
        dragTo(y);
    }

    private void dragTo(float y) {
        if (page == null) {
            return;
        }
        float raw = Math.max(0f, y - dragStartY);
        float t = raw * DRAG_DAMPING;
        if (t > openTranslatePx) {
            t = openTranslatePx + (t - openTranslatePx) * OVER_OPEN_DAMPING;
            t = Math.min(t, openTranslatePx + maxOverPullPx);
        }
        applyTranslation(t);
    }

    private void finishPull() {
        if (page == null) {
            return;
        }
        float t = page.getTranslationY();
        if (t >= thresholdPx) {
            // Snap open at the full gap (already includes the safe area); never
            // reload or refresh the page automatically.
            animateTo(openTranslatePx, State.OPEN);
        } else {
            animateTo(0f, State.CLOSED);
        }
    }

    private void animateTo(final float target, final State endState) {
        cancelAnimator();
        if (page == null) {
            return;
        }
        final float from = page.getTranslationY();
        if (Math.abs(target - from) < 0.5f) {
            applyTranslation(target);
            completeSettle(endState);
            return;
        }
        state = (endState == State.OPEN) ? State.OPENING : State.CLOSING;
        final ValueAnimator anim = ValueAnimator.ofFloat(from, target);
        anim.setDuration(SETTLE_DURATION_MS);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> applyTranslation((Float) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animator != animation) {
                    return;
                }
                animator = null;
                applyTranslation(target);
                completeSettle(endState);
            }
        });
        animator = anim;
        anim.start();
    }

    private void cancelAnimator() {
        if (animator != null) {
            ValueAnimator a = animator;
            animator = null;
            a.cancel();
        }
    }

    private void completeSettle(State endState) {
        state = endState;
        if (endState == State.CLOSED) {
            if (hint != null) {
                hint.setVisibility(INVISIBLE);
                hint.setAlpha(0f);
            }
            if (actions != null) {
                actions.setAlpha(0f);
            }
            setRounded(false);
        } else if (endState == State.OPEN) {
            if (hint != null) {
                // The "继续下拉" hint belongs to the dragging phase only.
                hint.setVisibility(INVISIBLE);
                hint.setAlpha(0f);
            }
            if (actions != null) {
                actions.setAlpha(1f);
            }
            setRounded(true);
        }
    }

    private void setRounded(boolean value) {
        if (rounded == value || page == null) {
            rounded = value;
            return;
        }
        rounded = value;
        page.setClipToOutline(value);
        page.invalidateOutline();
    }

    /**
     * Applies a translation to the page layer and updates the visual phase
     * (round top edge, fading buttons, drag-only hint). When t == 0 no clipping
     * is applied at all, so with a resting safe area S > 0 the page still has a
     * straight, unclipped top edge (only the dark safe pad sits above it).
     */
    private void applyTranslation(float t) {
        if (page == null) {
            return;
        }
        page.setTranslationY(t);
        boolean pulled = t > 0.5f;
        setRounded(pulled);
        if (actions != null) {
            float progress = openTranslatePx > 0f
                    ? Math.max(0f, Math.min(1f, t / openTranslatePx)) : 0f;
            actions.setAlpha(pulled ? progress : 0f);
        }
        if (hint != null) {
            boolean showHint = state == State.PULLING && pulled;
            if (showHint) {
                hint.setVisibility(VISIBLE);
                float fade = Math.max(0f,
                        Math.min(1f, t / Math.max(1f, 24f * density)));
                hint.setAlpha(fade);
            } else {
                hint.setAlpha(0f);
                hint.setVisibility(INVISIBLE);
            }
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimator();
        super.onDetachedFromWindow();
    }
}
