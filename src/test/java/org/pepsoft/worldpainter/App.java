package org.pepsoft.worldpainter;

/**
 * Instead of WorldPainter's main window, whose class needs JIDE to load: what
 * its tools call when a mouse button is pressed and released.
 */
public final class App
{
    private static final App INSTANCE = new App();
    private int autosavePauses;

    public static App getInstance() {
        return INSTANCE;
    }

    public void pauseAutosave() {
        autosavePauses++;
    }

    public void resumeAutosave() {
        autosavePauses--;
    }

    public boolean isAutosavePaused() {
        return autosavePauses > 0;
    }
}
