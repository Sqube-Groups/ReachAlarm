package com.sqube.reachalarm;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** The "About" sheet and the optional "Support Sqube" sheet it opens. */
final class About {
    private About() {}

    static void show(AppCompatActivity page) {
        BottomSheetDialog sheet = sheet(page, R.layout.sheet_about);
        ((TextView) sheet.findViewById(R.id.about_version)).setText(page.getString(R.string.about_version, BuildConfig.VERSION_NAME));
        sheet.findViewById(R.id.about_supporter).setVisibility(Support.isSupporter(page) ? View.VISIBLE : View.GONE);
        sheet.findViewById(R.id.about_support).setVisibility(Support.ON ? View.VISIBLE : View.GONE);
        sheet.findViewById(R.id.about_support).setOnClickListener(v -> {
            sheet.dismiss();
            new SupportSheet(page);
        });
        sheet.findViewById(R.id.about_privacy).setOnClickListener(v -> text(page, R.string.privacy, "privacy.txt"));
        sheet.findViewById(R.id.about_licences).setOnClickListener(v -> text(page, R.string.licences, "licences.txt"));
        sheet.findViewById(R.id.about_fix).setOnClickListener(v -> {
            try {
                page.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/fixthemap")));
            } catch (ActivityNotFoundException e) { // a phone without a browser
                v.setEnabled(false);
            }
        });
        sheet.show();
    }

    private static BottomSheetDialog sheet(AppCompatActivity page, int layout) {
        BottomSheetDialog s = new BottomSheetDialog(page);
        s.setContentView(layout);
        s.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        s.getBehavior().setSkipCollapsed(true);
        return s;
    }

    private static void text(AppCompatActivity page, int title, String file) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = page.getAssets().open(file)) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            new MaterialAlertDialogBuilder(page).setTitle(title).setMessage(out.toString("UTF-8"))
                    .setPositiveButton(R.string.done, null).show();
        } catch (IOException e) {
            throw new IllegalStateException("missing " + file, e);
        }
    }

    /** Every price here comes from Google Play. */
    private static final class SupportSheet implements Support.Listener {
        private final AppCompatActivity page;
        private final BottomSheetDialog sheet;
        private final LinearLayout amounts;
        private final TextView message;
        private final Support support;

        SupportSheet(AppCompatActivity page) {
            this.page = page;
            sheet = sheet(page, R.layout.sheet_support);
            amounts = sheet.findViewById(R.id.support_amounts);
            message = sheet.findViewById(R.id.support_message);
            support = new Support(page, this);
            sheet.setOnDismissListener(d -> support.close());
            sheet.show();
            support.open();
        }

        @Override public void onChanged() {
            sheet.findViewById(R.id.support_badge).setVisibility(Support.isSupporter(page) ? View.VISIBLE : View.GONE);
            amounts.removeAllViews();
            if (support.state == Support.State.LOADING) {
                say(R.string.support_loading);
            } else if (support.state == Support.State.UNAVAILABLE) {
                say(R.string.support_none);
                add(page.getString(R.string.retry), support::open);
            } else {
                message.setVisibility(View.GONE);
                for (Support.Offer o : support.offers) {
                    add(page.getString(R.string.support_amount, name(o.id), o.price), () -> support.buy(page, o));
                }
            }
        }

        private String name(String id) {
            return page.getResources().getStringArray(R.array.support_names)[Support.IDS.indexOf(id)];
        }

        private void add(String label, Runnable action) {
            MaterialButton b = (MaterialButton) page.getLayoutInflater().inflate(R.layout.row_amount, amounts, false);
            b.setText(label);
            b.setOnClickListener(v -> action.run());
            amounts.addView(b);
        }

        @Override public void onEvent(Support.Event e) {
            say(e == Support.Event.THANKS ? R.string.support_thanks : e == Support.Event.PENDING ? R.string.support_pending
                    : e == Support.Event.CANCELLED ? R.string.support_cancelled : R.string.support_failed);
        }

        private void say(int text) {
            message.setText(text);
            message.setVisibility(View.VISIBLE);
        }
    }
}
