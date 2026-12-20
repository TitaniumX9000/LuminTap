package net.stellafield.lumintap;

import android.app.Application;

/** Application entry point ensuring the Rust core engine is initialized early. */
public class LuminTapApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        NativeCore.ensureLoaded();
    }
}
