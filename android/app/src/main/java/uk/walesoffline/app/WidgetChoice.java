package uk.walesoffline.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.util.List;

/** Asks which section a widget shows. Opened from the section's name on the widget, or by the home screen. */
public class WidgetChoice extends Activity {
    static Intent open(Context c, int id) {
        // The address keeps the widgets' taps apart.
        return new Intent(c, WidgetChoice.class).setData(Uri.parse("walesfork://widget/" + id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));  // Leaving without a choice keeps the widget as it is
        if (id == 0) { finish(); return; }
        List<String> all = Feeds.choices();
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).isEmpty() ? Welsh.t(this, "My area") + " (" + Welsh.t(this, Feeds.area(this)) + ")" : Welsh.t(this, all.get(i));
        new AlertDialog.Builder(this).setTitle(Welsh.t(this, "Show in this widget"))
            .setSingleChoiceItems(names, all.indexOf(Widget.section(this, id)), (d, i) -> {
                Widget.section(this, id, all.get(i));
                Widget.refresh(this);
                d.dismiss();
            })
            .setNegativeButton(Welsh.t(this, "Cancel"), null).setOnDismissListener(d -> finish()).show();
    }
}
