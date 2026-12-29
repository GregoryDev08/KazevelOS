package com.gresoft.carlauncher;

import android.app.Activity;
import android.os.Bundle;

/**
 * Actividad fantasma invisible usada por {@link FreeformHost} para acotar los IDs de tarea
 * creados al lanzar una app en ventana libre (sin APIs ocultas ni root).
 */
public class TaskMarkActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        finish();
        overridePendingTransition(0, 0);
    }
}
