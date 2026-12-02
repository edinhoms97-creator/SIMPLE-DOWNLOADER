package com.smarted.simpledownloader;

import android.app.Application;

import com.smarted.simpledownloader.data.HubRepository;
import com.smarted.simpledownloader.ui.Fonts;

/** Inicializacao do processo: fontes e sincronizacao em tempo real. */
public final class SimpleDownloaderApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        Fonts.init(this);
        HubRepository.get(this).start();
    }
}
