package com.openterface.keymod.overlay;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/**
 * Quick action popup that appears when the floating dot is tapped.
 *
 * <p>Shows a compact menu with:
 * <ul>
 *   <li>Open App — bring KeyCmd to foreground</li>
 *   <li>Connect/Disconnect — toggle BLE connection</li>
 *   <li>Hide Overlay — stop the floating service</li>
 * </ul>
 */
public class QuickActionPopup {

    private static final String TAG = "QuickActionPopup";

    // Styling
    private static final int POPUP_WIDTH_DP = 180;
    private static final int POPUP_PADDING_DP = 8;
    private static final int ITEM_HEIGHT_DP = 48;
    private static final int ITEM_PADDING_H_DP = 16;
    private static final int TEXT_SIZE_SP = 14;
    private static final int CORNER_RADIUS_DP = 12;
    private static final int BG_COLOR_LIGHT = 0xFFFFFFFF;
    private static final int BG_COLOR_DARK = 0xFF2D2D2D;
    private static final int TEXT_COLOR_LIGHT = 0xFF212121;
    private static final int TEXT_COLOR_DARK = 0xFFE0E0E0;
    private static final int DIVIDER_COLOR_LIGHT = 0x1F000000;
    private static final int DIVIDER_COLOR_DARK = 0x1FFFFFFF;

    private final Context context;
    private final OnActionListener listener;
    private PopupWindow popupWindow;
    private boolean isDarkMode;

    public interface OnActionListener {
        void onOpenApp();
        void onToggleConnection();
        void onStopOverlay();
    }

    public QuickActionPopup(Context context, OnActionListener listener) {
        this.context = context;
        this.listener = listener;
        this.isDarkMode = isSystemDarkMode();
    }

    public void show(int anchorX, int anchorY) {
        if (popupWindow != null && popupWindow.isShowing()) {
            popupWindow.dismiss();
        }

        LinearLayout container = buildPopupContent();

        int widthPx = dpToPx(POPUP_WIDTH_DP);
        int heightPx = ViewGroup.LayoutParams.WRAP_CONTENT;

        popupWindow = new PopupWindow(
                container,
                widthPx,
                heightPx,
                true // focusable
        );

        popupWindow.setOutsideTouchable(true);
        popupWindow.setTouchable(true);
        popupWindow.setElevation(8f);

        // Background for shadow
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setColor(isDarkMode ? BG_COLOR_DARK : BG_COLOR_LIGHT);
        background.setCornerRadius(dpToPx(CORNER_RADIUS_DP));
        popupWindow.setBackgroundDrawable(background);

        // Dismiss listener
        popupWindow.setOnDismissListener(() -> popupWindow = null);

        // Show at anchor position
        // Position popup to the left of the dot if dot is on right side of screen
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int popupX;
        if (anchorX > screenWidth / 2) {
            // Dot on right side, show popup to the left
            popupX = anchorX - widthPx - dpToPx(8);
        } else {
            // Dot on left side, show popup to the right
            popupX = anchorX + dpToPx(48);
        }

        // Show as dropdown from top
        popupWindow.showAtLocation(
                container,
                Gravity.TOP | Gravity.START,
                popupX,
                anchorY
        );
    }

    public void dismiss() {
        if (popupWindow != null) {
            popupWindow.dismiss();
            popupWindow = null;
        }
    }

    public boolean isShowing() {
        return popupWindow != null && popupWindow.isShowing();
    }

    private LinearLayout buildPopupContent() {
        int paddingPx = dpToPx(POPUP_PADDING_DP);
        int itemHeightPx = dpToPx(ITEM_HEIGHT_DP);
        int itemPaddingH = dpToPx(ITEM_PADDING_H_DP);
        int dividerColor = isDarkMode ? DIVIDER_COLOR_DARK : DIVIDER_COLOR_LIGHT;
        int textColor = isDarkMode ? TEXT_COLOR_DARK : TEXT_COLOR_LIGHT;

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);

        // Item 1: Open App
        TextView openAppItem = createMenuItem("Open App", textColor, itemHeightPx, itemPaddingH);
        openAppItem.setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onOpenApp();
        });
        container.addView(openAppItem);

        // Divider
        container.addView(createDivider(dividerColor));

        // Item 2: Connect/Disconnect
        TextView connectItem = createMenuItem("Connect", textColor, itemHeightPx, itemPaddingH);
        connectItem.setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onToggleConnection();
        });
        container.addView(connectItem);

        // Divider
        container.addView(createDivider(dividerColor));

        // Item 3: Hide Overlay
        TextView hideItem = createMenuItem("Hide Overlay", textColor, itemHeightPx, itemPaddingH);
        hideItem.setOnClickListener(v -> {
            dismiss();
            if (listener != null) listener.onStopOverlay();
        });
        container.addView(hideItem);

        return container;
    }

    private TextView createMenuItem(String text, int textColor, int heightPx, int paddingH) {
        TextView itemView = new TextView(context);
        itemView.setText(text);
        itemView.setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP);
        itemView.setTextColor(textColor);
        itemView.setGravity(Gravity.CENTER_VERTICAL);
        itemView.setPadding(paddingH, 0, paddingH, 0);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                heightPx
        );
        itemView.setLayoutParams(params);

        // Ripple effect
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
        itemView.setBackgroundResource(outValue.resourceId);
        itemView.setClickable(true);
        itemView.setFocusable(true);

        return itemView;
    }

    private View createDivider(int color) {
        View divider = new View(context);
        divider.setBackgroundColor(color);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                1
        );
        params.setMargins(dpToPx(8), 0, dpToPx(8), 0);
        divider.setLayoutParams(params);
        return divider;
    }

    private boolean isSystemDarkMode() {
        int nightModeFlags = context.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private int dpToPx(int dp) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp,
                context.getResources().getDisplayMetrics()
        );
    }
}
