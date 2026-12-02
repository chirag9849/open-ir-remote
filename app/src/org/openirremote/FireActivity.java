package org.openirremote;

import android.app.Activity;
import android.os.Bundle;

/** Invisible screen behind home-screen shortcuts: hands the send to LinkService and closes at once. */
public class FireActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra("device");
        if (id != null) LinkService.fire(this, id, getIntent().getBooleanExtra("on", true));
        finish();
        overridePendingTransition(0, 0);
    }
}
