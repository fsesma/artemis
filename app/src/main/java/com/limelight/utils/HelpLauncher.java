package com.limelight.utils;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.limelight.HelpActivity;

public class HelpLauncher {
    public static void launchUrl(Context context, String url) {
        if (url.startsWith("@")) {
            try {
                int resId = Integer.parseInt(url.substring(1));
                url = context.getString(resId);
            } catch (Exception ignored) {

            }
        }
        // Try to launch the default browser
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setData(Uri.parse(url));
            context.startActivity(i);
            return;
        } catch (Exception e) {
            // This is only supposed to throw ActivityNotFoundException but
            // it can (at least) also throw SecurityException if a user's default
            // browser is not exported. We'll catch everything to workaround this.

            // Fall through
        }

        // No browser available
        // We'll launch our WebView activity
        Intent i = new Intent(context, HelpActivity.class);
        i.setData(Uri.parse(url));
        context.startActivity(i);
    }

    // Ayuda propia de PULSAR (docs/AYUDA.md); HEAD = rama por defecto del repositorio
    private static final String HELP_URL = "https://github.com/XCarlosEduardoX/PULSAR/blob/HEAD/docs/AYUDA.md";

    public static void launchSetupGuide(Context context) {
        launchUrl(context, HELP_URL + "#configuración-inicial");
    }

    public static void launchTroubleshooting(Context context) {
        launchUrl(context, HELP_URL + "#solución-de-problemas");
    }
}
