package com.anbanic.rgsettings.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** So a porta: abre os ajustes do aparelho (gbdroid.menu) na mesma tarefa e sai. */
public class SettingsMainActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { startActivity(new Intent().setClassName("gbdroid.menu", "gbdroid.menu.Ajustes")); } catch (Exception x) { android.util.Log.w("GBDroid", x); }
        finish();
    }
}
