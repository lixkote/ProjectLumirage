package org.lumirage.hook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.List;

// old android style drawer pages, stock icons and listeners
final class AppPager extends ViewGroup {
    private final List<View> mIcons = new ArrayList<>();
    private final OverScroller mScroller;
    private final int mSlop, mMinFling;
    private final Paint mDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int mCols = 5, mRows = 5, mCellH;
    private int mPage, mPageCount = 1;
    private float mDownX, mDownY, mLastX;
    private boolean mDragging;
    private VelocityTracker mVt;
    int dotColor = 0xFFFFFFFF;
    int appsSig, appsCount = -1;
    long builtAt;

    AppPager(Context c) {
        super(c);
        mScroller = new OverScroller(c, new PathInterpolator(0.2f, 0f, 0f, 1f));
        ViewConfiguration vc = ViewConfiguration.get(c);
        mSlop = vc.getScaledTouchSlop();
        mMinFling = vc.getScaledMinimumFlingVelocity() * 4;
        setWillNotDraw(false);
        setClipToPadding(false);
    }

    private int mWantRows;

    void setGrid(int cols, int rows, int cellH) {
        if (cols > 0) mCols = cols;
        mWantRows = Math.max(0, rows);
        if (cellH > 0) mCellH = cellH;
        requestLayout();
    }

    void setApps(List<?> apps, int layout, Binder bind) {
        removeAllViews();
        mIcons.clear();
        LayoutInflater inf = LayoutInflater.from(getContext());
        for (Object a : apps) {
            View v;
            try {
                v = inf.inflate(layout, this, false);
                bind.bind(v, a);
            } catch (Throwable t) {
                H.log("pager icon", t);
                continue;
            }
            mIcons.add(v);
            addView(v);
        }
        requestLayout();
    }

    interface Binder { void bind(View icon, Object app) throws Throwable; }

    int pageCount() { return mPageCount; }

    void resetPage() {
        mScroller.forceFinished(true);
        mPage = 0;
        scrollTo(0, 0);
    }

    private int pageWidth() { return Math.max(1, getWidth()); }

    private static final int DOTS = 28;

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        setMeasuredDimension(w, h);
        int innerW = w - getPaddingLeft() - getPaddingRight();
        int innerH = h - getPaddingTop() - getPaddingBottom() - dp(DOTS);
        int natural = mCellH > 0 ? mCellH : dp(96);
        int fit = Math.max(1, innerH / Math.max(1, Math.round(natural * 0.7f)));
        mRows = mWantRows > 0 ? Math.min(mWantRows, fit) : Math.max(1, innerH / natural);
        int cellW = Math.max(1, innerW / mCols);
        int slotH = Math.max(1, innerH / mRows);
        int per = mRows * mCols;
        mPageCount = Math.max(1, (mIcons.size() + per - 1) / per);
        for (View v : mIcons) {
            v.measure(MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.min(slotH, natural), MeasureSpec.AT_MOST));
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t;
        int innerW = w - getPaddingLeft() - getPaddingRight();
        int innerH = h - getPaddingTop() - getPaddingBottom() - dp(DOTS);
        int cellW = Math.max(1, innerW / mCols);
        int slotH = Math.max(1, innerH / mRows);
        int per = mRows * mCols;
        int left0 = getPaddingLeft() + (innerW - cellW * mCols) / 2;
        for (int i = 0; i < mIcons.size(); i++) {
            View v = mIcons.get(i);
            int page = i / per, inPage = i % per, row = inPage / mCols, col = inPage % mCols;
            int x = page * w + left0 + col * cellW;
            int y = getPaddingTop() + row * slotH + (slotH - v.getMeasuredHeight()) / 2;
            v.layout(x, y, x + cellW, y + v.getMeasuredHeight());
        }
        mPage = Math.min(mPage, mPageCount - 1);
        if (!mDragging && mScroller.isFinished()) scrollTo(mPage * w, 0);
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (mPageCount < 2) return;
        float r = dp(3.5f), gap = dp(10);
        float total = (mPageCount - 1) * gap;
        float cx0 = getScrollX() + getWidth() / 2f - total / 2f;
        float cy = getHeight() - getPaddingBottom() - dp(DOTS) / 2f;
        float pos = getScrollX() / (float) pageWidth();
        for (int i = 0; i < mPageCount; i++) {
            float near = Math.max(0f, 1f - Math.abs(pos - i));
            mDot.setColor(dotColor);
            mDot.setAlpha(Math.round(255 * (0.35f + 0.65f * near)));
            c.drawCircle(cx0 + i * gap, cy, r * (1f + 0.3f * near), mDot);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = mLastX = e.getX();
                mDownY = e.getY();
                mDragging = !mScroller.isFinished();
                if (mDragging) { mScroller.forceFinished(true); startTracking(e); }
                return mDragging;
            case MotionEvent.ACTION_MOVE: {
                float dx = Math.abs(e.getX() - mDownX), dy = Math.abs(e.getY() - mDownY);
                if (dx > mSlop && dx > dy * 1.2f) {
                    mDragging = true;
                    mLastX = e.getX();
                    startTracking(e);
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            }
            default:
                return mDragging;
        }
    }

    private void startTracking(MotionEvent e) {
        if (mVt == null) mVt = VelocityTracker.obtain();
        mVt.clear();
        mVt.addMovement(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (mVt == null) mVt = VelocityTracker.obtain();
        mVt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = mLastX = e.getX();
                mDownY = e.getY();
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!mDragging) {
                    float dx = Math.abs(e.getX() - mDownX), dy = Math.abs(e.getY() - mDownY);
                    if (dx > mSlop && dx > dy) { mDragging = true; getParent().requestDisallowInterceptTouchEvent(true); }
                    else return true;
                }
                float d = mLastX - e.getX();
                mLastX = e.getX();
                int max = (mPageCount - 1) * pageWidth();
                float nx = getScrollX() + d;
                if (nx < 0 || nx > max) nx = getScrollX() + d * 0.35f;
                scrollTo(Math.round(nx), 0);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mDragging) {
                    mVt.computeCurrentVelocity(1000);
                    float vx = mVt.getXVelocity();
                    float pos = getScrollX() / (float) pageWidth();
                    int target;
                    if (Math.abs(vx) > mMinFling) target = vx < 0 ? (int) Math.floor(pos) + 1 : (int) Math.ceil(pos) - 1;
                    else target = Math.round(pos);
                    snapTo(target);
                }
                mDragging = false;
                return true;
            }
        }
        return true;
    }

    void snapTo(int page) {
        page = Math.max(0, Math.min(mPageCount - 1, page));
        if (page != mPage) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        mPage = page;
        int dx = page * pageWidth() - getScrollX();
        mScroller.startScroll(getScrollX(), 0, dx, 0, Math.min(450, 180 + Math.abs(dx) / 3));
        postInvalidateOnAnimation();
    }

    @Override public void computeScroll() {
        if (mScroller.computeScrollOffset()) {
            scrollTo(mScroller.getCurrX(), 0);
            postInvalidateOnAnimation();
        }
    }

    @Override public boolean canScrollHorizontally(int dir) {
        return dir < 0 ? getScrollX() > 0 : getScrollX() < (mPageCount - 1) * pageWidth();
    }

    @Override public boolean canScrollVertically(int dir) { return false; }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
