package com.kazevel.os;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.view.View;

/** Capa de presentacion de un estilo de inicio alterno. WebHomeActivity le empuja los datos; nunca contiene logica de negocio. */
interface ThemeOverlay {
    View asView();

    void refresh();

    void invalidateCar();

    void setSpeed(int kmh);

    void setClock(CharSequence time, CharSequence day);

    void setNav(Drawable icon, CharSequence name);

    void setWeather(Weather w);

    void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing);

    void setProgress(float fraction, CharSequence elapsed, CharSequence remaining);

    void onLocation(Location l);

    /** Vista del bloque de reproductor para detectar deslizar izquierda/derecha (siguiente/anterior). */
    default View mediaSwipeView() { return null; }

    /** Onda con seek tactil dentro del reproductor (para no pisar el arrastre de progreso). */
    default View mediaWaveView() { return null; }

    /** La actividad esta visible (true) u oculta (false): las capas animadas arrancan/paran sus temporizadores. */
    default void setActive(boolean on) { }

    /** Aviso cuando cambia la orientación o tamaño de pantalla. */
    default void onOrientationChanged() { }

    /** Oculta ventanas libres activas (obligatorio antes de abrir diálogos/cajón de apps). */
    default void hideEmbeddedWindows() { }

    /** Hooks opcionales para sincronizar ventanas libres con el ciclo de vida del host. */
    default void onHostStart() { }

    default void onHostStop() { }

    default void onHostTopChanged(boolean isTop) { }

    default void onHomePressed() { }

    /** Ancla de la zona de mapa/app donde se puede abrir una ventana libre (Waze/Maps/Spotify). */
    default View embeddedWindowAnchor() { return null; }

    /** Libera lo que la capa tomo prestado de la pantalla clasica (p. ej. el mapa). */
    void release();
}
