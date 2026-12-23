package com.ahmed.bayan;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Tells the user how the install ended, in plain words. */
public class InstallResultReceiver extends BroadcastReceiver {

    public static final String EXTRA_SESSION = "session";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        int text;
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirm);
                    return;
                } catch (Throwable ignored) {}
            }
            text = R.string.update_install_failed;
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            text = R.string.update_installed;
        } else {
            text = R.string.update_install_failed;
        }
        String body = context.getString(text);
        if (message != null && message.length() > 0 && status != PackageInstaller.STATUS_SUCCESS) {
            body = body + " (" + message + ")";
        }
        try {
            Toast.makeText(context, body, Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {}
    }
}
