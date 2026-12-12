package com.codex.changingfixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Test-only screen that inserts a second Share action during tree inspection. */
public final class MainActivity extends Activity {
    private LinearLayout page;
    private boolean secondAdded;
    private int queries;
    private int switchAfter;
    private boolean synchronous;
    private boolean replaceAfterShare;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        configure();
        showInitialScreen();
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        configure();
        showInitialScreen();
    }

    private void configure() {
        int requested = getIntent().getIntExtra("switch_after", -1);
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        android.content.SharedPreferences.Editor update = preferences.edit();
        if (requested > 0) update.putInt("switch_after", requested);
        if (getIntent().hasExtra("synchronous")) update.putBoolean("synchronous",
            getIntent().getBooleanExtra("synchronous", false));
        if (getIntent().hasExtra("replace_after_share")) update.putBoolean("replace_after_share",
            getIntent().getBooleanExtra("replace_after_share", false));
        update.apply();
        switchAfter = getPreferences(MODE_PRIVATE).getInt("switch_after", 3);
        synchronous = getPreferences(MODE_PRIVATE).getBoolean("synchronous", false);
        replaceAfterShare = getPreferences(MODE_PRIVATE).getBoolean("replace_after_share", false);
    }

    private void showInitialScreen() {
        queries = 0;
        secondAdded = false;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(48, 96, 48, 48);
        TextView heading = new TextView(this);
        heading.setText("Share controls change during Accessibility reads");
        heading.setTextSize(22);
        page.addView(heading);
        Button first = shareButton(R.id.first_share_button, "Share");
        first.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                int query = ++queries;
                Log.d("ChangingShareFixture", "Share node query=" + query +
                    " threshold=" + switchAfter + " synchronous=" + synchronous);
                if (!replaceAfterShare && !secondAdded && query >= switchAfter) {
                    secondAdded = true;
                    if (synchronous) addSecondShare();
                    else page.post(() -> addSecondShare());
                }
            }
        });
        page.addView(first, new LinearLayout.LayoutParams(420, 140));
        setContentView(page);
        Log.d("ChangingShareFixture", "Initial Share action shown threshold=" + switchAfter);
    }

    private void addSecondShare() {
        TextView post = new TextView(this);
        post.setText("Second post appeared");
        post.setTextSize(20);
        post.setPadding(0, 80, 0, 24);
        page.addView(post);
        page.addView(shareButton(R.id.second_share_button, "Share 2"),
            new LinearLayout.LayoutParams(420, 140));
        Log.d("ChangingShareFixture", "Second Share action shown after query=" + queries);
    }

    private Button shareButton(int id, String label) {
        Button button = new Button(this);
        button.setId(id);
        button.setText(label);
        button.setContentDescription(label);
        button.setOnClickListener(view -> {
            if (replaceAfterShare && id == R.id.first_share_button && !secondAdded) {
                secondAdded = true;
                int index = page.indexOfChild(view);
                page.removeView(view);
                page.addView(shareButton(R.id.second_share_button, "Share"), index,
                    new LinearLayout.LayoutParams(420, 140));
                Log.d("ChangingShareFixture", "Replaced Share action while sheet opens");
            }
            new AlertDialog.Builder(this)
                .setItems(new String[] { "Copy link" }, (dialog, which) -> { })
                .show();
        });
        return button;
    }
}
