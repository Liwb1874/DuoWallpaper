package com.rpduo.wallpaper;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Path;
import android.graphics.Rect;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;

/**
 * 只做一件事：当 App 启动系统壁纸裁剪器、并且等待“仅底部屏幕”确认时，
 * 自动找到这个按钮并点击它。
 *
 * 该服务只在设置下屏壁纸的几秒内工作；packageNames 也限制为系统裁剪器。
 */
public class AutoConfirmService extends AccessibilityService {

    public static volatile boolean pending = false;
    public static volatile long pendingAt = 0L;
    public static volatile long lastClickedAt = 0L;

    private static final long PENDING_TIMEOUT_MS = 12_000L;

    public static void requestAutoConfirm() {
        pendingAt = System.currentTimeMillis();
        pending = true;
    }

    public static void cancelAutoConfirm() {
        pending = false;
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
        if (pkg == null || !"com.android.wallpapercropper".contentEquals(pkg)) return;

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        AccessibilityNodeInfo target = findTarget(root);
        if (target == null) return;

        boolean clicked = clickNode(target);
        if (!clicked) {
            clicked = tapNode(target);
        }
        if (clicked) {
            pending = false;
            lastClickedAt = System.currentTimeMillis();
        }
    }

    private AccessibilityNodeInfo findTarget(AccessibilityNodeInfo root) {
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int guard = 0;
        while (!queue.isEmpty() && guard++ < 600) {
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
        for (int i = 0; i < 5 && current != null; i++) {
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
}
