package com.rpduo.wallpaper;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.List;

/**
 * 只做一件事：当 App 启动系统壁纸裁剪器、并且等待“仅底部屏幕”确认时，
 * 自动找到这个按钮并点击它。
 *
 * 注意：裁剪器在 display 2 上，getRootInActiveWindow() 有时返回上屏窗口，
 * 所以这里遍历 getWindows() 查找 com.android.wallpapercropper 的窗口，
 * 并且做短时间重试，避免第一次打开时节点还没准备好。
 */
public class AutoConfirmService extends AccessibilityService {

    public static volatile boolean pending = false;
    public static volatile long pendingAt = 0L;
    public static volatile long lastClickedAt = 0L;

    private static volatile boolean connected = false;
    private static final long PENDING_TIMEOUT_MS = 15_000L;
    // 裁剪器第一次打开时，ActionBar 往往比图片先出现。
    // 等图片解码/布局完成再点“仅底部屏幕”，否则第一次点击会空转。
    private static final long FIRST_CLICK_DELAY_MS = 1_200L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean retryRunning = false;

    public static void requestAutoConfirm() {
        pendingAt = System.currentTimeMillis();
        pending = true;
    }

    public static void cancelAutoConfirm() {
        pending = false;
    }

    public static boolean isConnected() {
        return connected;
    }

    public static boolean isEnabled(Context context) {
        try {
            int enabled = Settings.Secure.getInt(
                    context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0);
            if (enabled != 1) return false;

            String services = Settings.Secure.getString(
                    context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (services == null) return false;

            ComponentName component = new ComponentName(context, AutoConfirmService.class);
            String flat = component.flattenToString();
            String shortFlat = context.getPackageName() + "/." + AutoConfirmService.class.getSimpleName();
            return services.contains(flat) || services.contains(shortFlat)
                    || services.contains(AutoConfirmService.class.getName());
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!pending) return;
        if (System.currentTimeMillis() - pendingAt > PENDING_TIMEOUT_MS) {
            pending = false;
            return;
        }
        if (event == null) return;

        CharSequence pkg = event.getPackageName();
        if (pkg != null && "com.android.wallpapercropper".contentEquals(pkg)) {
            startRetryChain();
        }
    }

    private void startRetryChain() {
        if (retryRunning) return;
        retryRunning = true;
        handler.postDelayed(() -> retryStep(0), FIRST_CLICK_DELAY_MS);
    }

    private void retryStep(int attempt) {
        if (!pending || attempt > 8
                || System.currentTimeMillis() - pendingAt > PENDING_TIMEOUT_MS) {
            retryRunning = false;
            return;
        }

        AccessibilityNodeInfo target = findTargetInWindows();
        if (target != null) {
            boolean clicked = clickNode(target);
            if (!clicked) clicked = tapNode(target);
            if (clicked) {
                pending = false;
                lastClickedAt = System.currentTimeMillis();
                retryRunning = false;
                return;
            }
        }

        handler.postDelayed(() -> retryStep(attempt + 1), 250L);
    }

    private AccessibilityNodeInfo findTargetInWindows() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window == null) continue;
                    AccessibilityNodeInfo root = window.getRoot();
                    if (root == null) continue;
                    CharSequence pkg = root.getPackageName();
                    if (pkg != null && !"com.android.wallpapercropper".contentEquals(pkg)) {
                        continue;
                    }
                    AccessibilityNodeInfo target = findTarget(root);
                    if (target != null) return target;
                }
            }
        } catch (Exception ignored) {
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        CharSequence pkg = root.getPackageName();
        if (pkg != null && !"com.android.wallpapercropper".contentEquals(pkg)) {
            return null;
        }
        return findTarget(root);
    }

    private AccessibilityNodeInfo findTarget(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int guard = 0;
        while (!queue.isEmpty() && guard++ < 800) {
            AccessibilityNodeInfo node = queue.poll();
            if (node == null) continue;

            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            if (isTargetText(text) || isTargetText(desc)) {
                return node;
            }

            int count = node.getChildCount();
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return null;
    }

    private boolean isTargetText(CharSequence value) {
        if (value == null) return false;
        String s = value.toString().trim();
        return s.equals("仅底部屏幕")
                || s.equals("Only bottom screen")
                || s.equals("Only bottom")
                || s.contains("仅底部");
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        for (int i = 0; i < 6 && current != null; i++) {
            if (current.isClickable()) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            current = current.getParent();
        }
        return false;
    }

    private boolean tapNode(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) return false;

        Path path = new Path();
        path.moveTo(bounds.centerX(), bounds.centerY());
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0L, 60L))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    @Override
    public void onInterrupt() {
        // no-op
    }

    @Override
    public void onDestroy() {
        connected = false;
        retryRunning = false;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
