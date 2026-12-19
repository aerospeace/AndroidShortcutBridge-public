package com.shortcutbridge.probe;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Bundle;

import java.util.Arrays;

/**
 * Runs in the test APK's own process and UID (written in Java because the test APK does not bundle
 * the Kotlin runtime) and publishes or modifies its dynamic shortcuts.
 */
public class ProbePublisherActivity extends Activity {
    public static final String EXTRA_OP = "op";
    public static final String OP_PUBLISH = "publish";
    public static final String OP_REMOVE_DYNAMIC = "remove_dynamic";
    public static final String OP_DISABLE = "disable";
    public static final String ID_PINNED = "probe_pinned";
    public static final String ID_UNPINNED = "probe_unpinned";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ShortcutManager sm = getSystemService(ShortcutManager.class);
        String op = getIntent().getStringExtra(EXTRA_OP);
        if (op == null || OP_PUBLISH.equals(op)) {
            sm.removeAllDynamicShortcuts();
            try {
                sm.enableShortcuts(Arrays.asList(ID_PINNED, ID_UNPINNED));
            } catch (RuntimeException ignored) {
                // Nothing to re-enable on first run.
            }
            sm.setDynamicShortcuts(Arrays.asList(shortcut(ID_PINNED, "Probe pinned"), shortcut(ID_UNPINNED, "Probe unpinned")));
        } else if (OP_REMOVE_DYNAMIC.equals(op)) {
            sm.removeAllDynamicShortcuts();
        } else if (OP_DISABLE.equals(op)) {
            sm.disableShortcuts(Arrays.asList(ID_PINNED, ID_UNPINNED), "Disabled by probe");
        }
        finish();
    }

    private ShortcutInfo shortcut(String id, String label) {
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setClassName(getPackageName(), ProbeTargetActivity.class.getName())
                .putExtra("id", id);
        return new ShortcutInfo.Builder(this, id).setShortLabel(label).setIntent(intent).build();
    }
}
