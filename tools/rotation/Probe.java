package test.rotation;

import android.app.Instrumentation;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;

public final class Probe extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        Bundle result = new Bundle();
        try {
            Context c = getTargetContext();
            var info = c.getPackageManager().getPackageInfo(c.getPackageName(),
                    PackageManager.GET_SIGNING_CERTIFICATES);
            var history = info.signingInfo.getSigningCertificateHistory();
            boolean ok = history.length == 2 && info.getLongVersionCode() > 19
                    && "crystalDay".equals(c.getSharedPreferences("app", 0).getString("style", ""))
                    && c.getFileStreamPath("before-rotation").isFile();
            result.putString("migration", ok ? "passed" : "failed");
        } catch (Exception e) {
            result.putString("migration", e.getClass().getName());
        }
        finish(0, result);
    }
}
