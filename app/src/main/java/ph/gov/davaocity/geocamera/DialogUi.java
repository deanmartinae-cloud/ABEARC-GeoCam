package ph.gov.davaocity.geocamera;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

final class DialogUi {
    private DialogUi() {}

    static void show(AlertDialog dialog) {
        dialog.setOnShowListener(ignored -> apply(dialog));
        dialog.show();
    }

    static void showBlockingProgress(AlertDialog dialog) {
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        show(dialog);
    }

    static void apply(AlertDialog dialog) {
        if (dialog == null) return;
        Window window = dialog.getWindow();
        if (window != null) window.setBackgroundDrawableResource(R.drawable.dialog_rounded_bg);
        int accent = ContextCompat.getColor(dialog.getContext(), R.color.colorAccentBlue);
        int text = ContextCompat.getColor(dialog.getContext(), R.color.colorTextPrimary);
        style(dialog.getButton(AlertDialog.BUTTON_POSITIVE), accent);
        style(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), accent);
        style(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), text);
    }

    static void showLocationChooser(Context context, Runnable openGeoCamera,
                                    Runnable openOtherMaps) {
        LinearLayout choices = new LinearLayout(context);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(0, dp(context, 4), 0, dp(context, 4));
        View geoCamera = locationChoice(context, R.drawable.ic_zoning_map,
                "GeoCamera zoning map", "View the location with offline zoning boundaries");
        View otherMaps = locationChoice(context, R.drawable.ic_map_pin,
                "Other map apps", "Open the location in an installed map app");
        choices.addView(geoCamera);
        View divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.colorDivider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1));
        dividerParams.setMarginStart(dp(context, 72));
        choices.addView(divider, dividerParams);
        choices.addView(otherMaps);

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Open location with")
                .setView(choices)
                .setNegativeButton("Cancel", null)
                .create();
        geoCamera.setOnClickListener(v -> {
            dialog.dismiss();
            openGeoCamera.run();
        });
        otherMaps.setOnClickListener(v -> {
            dialog.dismiss();
            openOtherMaps.run();
        });
        show(dialog);
    }

    static void showAbeArcDestinationChooser(
            Context context,
            int photoCount,
            Runnable sendToMyDrive,
            Runnable sendToMap) {
        LinearLayout choices = new LinearLayout(context);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(0, dp(context, 4), 0, dp(context, 4));
        View myDrive = locationChoice(
                context,
                R.drawable.ic_folder,
                "My Drive",
                "Keep private in organized ABEDGEOCAM Uploads folders");
        View map = locationChoice(
                context,
                R.drawable.ic_map_pin,
                "Geotag Map",
                "Add stamped field photos to Geotag Map");
        choices.addView(myDrive);
        View divider = new View(context);
        divider.setBackgroundColor(ContextCompat.getColor(context, R.color.colorDivider));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1));
        dividerParams.setMarginStart(dp(context, 72));
        choices.addView(divider, dividerParams);
        choices.addView(map);

        String countLabel = photoCount + " photo" + (photoCount == 1 ? "" : "s");
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Send " + countLabel + " to")
                .setView(choices)
                .setNegativeButton("Cancel", null)
                .create();
        myDrive.setOnClickListener(v -> {
            dialog.dismiss();
            sendToMyDrive.run();
        });
        map.setOnClickListener(v -> {
            dialog.dismiss();
            sendToMap.run();
        });
        show(dialog);
    }

    private static View locationChoice(Context context, int iconResource,
                                       String title, String description) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 12));
        row.setMinimumHeight(dp(context, 72));
        row.setClickable(true);
        row.setFocusable(true);
        TypedValue selectable = new TypedValue();
        if (context.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, selectable, true)) {
            row.setBackgroundResource(selectable.resourceId);
        }

        int accent = ContextCompat.getColor(context, R.color.colorAccentBlue);
        GradientDrawable iconBackground = new GradientDrawable();
        iconBackground.setShape(GradientDrawable.OVAL);
        iconBackground.setColor(ContextCompat.getColor(context, R.color.colorSelectedSurface));
        ImageView icon = new ImageView(context);
        icon.setImageResource(iconResource);
        icon.setImageTintList(ColorStateList.valueOf(accent));
        icon.setBackground(iconBackground);
        icon.setPadding(dp(context, 9), dp(context, 9), dp(context, 9), dp(context, 9));
        row.addView(icon, new LinearLayout.LayoutParams(dp(context, 40), dp(context, 40)));

        LinearLayout text = new LinearLayout(context);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(context, 12));
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextColor(ContextCompat.getColor(context, R.color.colorTextPrimary));
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleView.setTypeface(titleView.getTypeface(), android.graphics.Typeface.BOLD);
        TextView descriptionView = new TextView(context);
        descriptionView.setText(description);
        descriptionView.setTextColor(
                ContextCompat.getColor(context, R.color.colorTextSecondary));
        descriptionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        descriptionView.setPadding(0, dp(context, 2), 0, 0);
        text.addView(titleView);
        text.addView(descriptionView);
        row.addView(text, textParams);
        return row;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static void style(Button button, int color) {
        if (button == null) return;
        button.setAllCaps(false);
        button.setTextColor(color);
    }
}
