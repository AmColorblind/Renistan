package com.renkayirt.kaydedici;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** FiltreServisi'ni on planda baslatir ("am startservice" arka plandaki uygulama icin Android 8+ reddediyor; zorlama
 *  7. tur Z6f'de filtre hic gorunmedi). Ekstralar ("kapat") servise aynen gecer. Hemen kapanir. */
public class FiltreActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent s = new Intent(this, FiltreServisi.class);
        if (getIntent() != null && getIntent().getExtras() != null) s.putExtras(getIntent().getExtras());
        startService(s);
        finish();
        overridePendingTransition(0, 0);
    }
}
