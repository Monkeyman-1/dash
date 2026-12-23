package uk.tinker.dash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Android closes the app to install a new version. This brings Dash straight back afterwards. */
public final class Updated extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
