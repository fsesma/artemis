package com.limelight;

import android.app.Application;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.limelight.profiles.ProfilesManager;

public class ArtemisApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // PULSAR v1 solo en español: también los textos del sistema y de las librerías.
        // API 33+ lo guarda el sistema (idioma por app); en versiones anteriores AppCompat lo aplica
        // a cada AppCompatActivity (todas las de la app lo son).
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("es"));
        ProfilesManager profilesManager = ProfilesManager.getInstance();
        if (!profilesManager.load(this)) {
            Toast.makeText(this, R.string.profile_manager_failed_to_load, Toast.LENGTH_LONG).show();
        }
    }
}