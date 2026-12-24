package org.lumirage.ui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

public class RouterActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String page = getIntent().getStringExtra("page");
        Uri u = getIntent().getData();
        if (page == null && u != null) page = u.getHost();
        Class<?> target;
        if (page == null) page = "";
        switch (page) {
            case "font": target = FontActivity.class; break;
            case "iconpack": target = IconPackActivity.class; break;
            case "clock": target = ClockActivity.class; break;
            case "panels": target = PanelsActivity.class; break;
            case "qs": target = QsStyleActivity.class; break;
            default: target = MainActivity.class; break;
        }
        startActivity(new Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
        finish();
        overridePendingTransition(0, 0);
    }
}
