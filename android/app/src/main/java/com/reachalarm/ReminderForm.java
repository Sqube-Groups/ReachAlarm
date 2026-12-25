package com.reachalarm;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** The page for one reminder: what, when, and how it sounds. The place comes from the map. */
final class ReminderForm {
    private final MainActivity app;
    private final Alarm a;
    private final ZoneId zone;
    private final BottomSheetDialog sheet;
    private final View form;
    private final EditText what;
    private final TextView date, time;
    private final Chip repeat;
    private final SoundForm sound;

    ReminderForm(MainActivity app, Alarm a) {
        this.app = app;
        this.a = a;
        zone = a.zone();
        sheet = new BottomSheetDialog(app);
        form = LayoutInflater.from(app).inflate(R.layout.form_reminder, null);
        what = form.findViewById(R.id.what);
        date = form.findViewById(R.id.date);
        time = form.findViewById(R.id.time);
        repeat = form.findViewById(R.id.repeat);
        sound = new SoundForm(app, form, a.sound, a.vibration);

        ((TextView) form.findViewById(R.id.form_title)).setText(a.id == 0 ? R.string.new_reminder : R.string.edit_reminder);
        TextView where = form.findViewById(R.id.form_where);
        where.setText(a.kind == Alarm.ARRIVE ? app.getString(R.string.sum_arrive, a.place)
                : a.kind == Alarm.LEAVE ? app.getString(R.string.sum_leave, a.place) : a.place);
        what.setText(a.text);
        repeat.setChecked(a.repeat);
        repeat.setText(a.kind == Alarm.TIME ? R.string.repeat_daily : R.string.every_time);
        repeat.setOnCheckedChangeListener((b, on) -> {
            if (on && a.kind != Alarm.TIME) { // one day and "every time" contradict each other
                a.date = null;
                a.time = null;
            }
            render();
        });
        if (a.kind == Alarm.TIME && a.date == null) a.date = LocalDate.now(zone);
        date.setOnClickListener(v -> pickDate());
        date.setOnLongClickListener(v -> {
            if (a.kind == Alarm.TIME) return false;
            a.date = null;
            a.time = null;
            render();
            return true;
        });
        time.setOnClickListener(v -> pickTime());
        form.findViewById(R.id.save).setOnClickListener(v -> save());
        render();

        sheet.setContentView(form);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.setOnDismissListener(d -> sound.stop());
        sheet.show();
    }

    private void render() {
        boolean clock = a.kind == Alarm.TIME;
        date.setText(a.date == null ? app.getString(R.string.any_day) : Text.day(a.date));
        time.setVisibility(a.date == null ? View.GONE : View.VISIBLE);
        time.setText(a.time == null ? app.getString(clock ? R.string.choose_time : R.string.any_time)
                : app.getString(clock ? R.string.at_clock : R.string.from_clock, Text.clock(app, a.time)));
        TextView z = form.findViewById(R.id.zone);
        boolean other = a.date != null && Zones.differs(zone, a.from());
        z.setVisibility(other ? View.VISIBLE : View.GONE);
        if (other) z.setText(app.getString(R.string.zone_note, Text.zone(zone)));
    }

    private void pickDate() {
        long today = LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        MaterialDatePicker.Builder<Long> b = MaterialDatePicker.Builder.datePicker()
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointForward.from(today)).build())
                .setSelection(a.date == null ? today : a.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli());
        if (a.kind != Alarm.TIME) b.setNegativeButtonText(R.string.any_day);
        MaterialDatePicker<Long> p = b.build();
        p.addOnPositiveButtonClickListener(ms -> {
            a.date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate();
            if (a.kind != Alarm.TIME) repeat.setChecked(false);
            render();
        });
        if (a.kind != Alarm.TIME) p.addOnNegativeButtonClickListener(v -> {
            a.date = null;
            a.time = null;
            render();
        });
        p.show(app.getSupportFragmentManager(), "date");
    }

    private void pickTime() {
        LocalTime t = a.time == null ? LocalTime.now(zone).plusHours(1).withMinute(0) : a.time;
        MaterialTimePicker p = new MaterialTimePicker.Builder()
                .setTimeFormat(android.text.format.DateFormat.is24HourFormat(app) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(t.getHour()).setMinute(t.getMinute()).build();
        p.addOnPositiveButtonClickListener(v -> {
            a.time = LocalTime.of(p.getHour(), p.getMinute());
            render();
        });
        p.show(app.getSupportFragmentManager(), "time");
    }

    private void save() {
        a.text = what.getText().toString().trim();
        if (a.text.isEmpty()) {
            what.setError(app.getString(R.string.what_missing));
            what.requestFocus();
            return;
        }
        if (a.kind == Alarm.TIME && a.time == null) {
            pickTime();
            return;
        }
        a.repeat = repeat.isChecked();
        long now = System.currentTimeMillis();
        if (a.kind == Alarm.TIME && a.nextTime(now) == 0 || a.until() > 0 && a.kind != Alarm.TIME && a.until() <= now) {
            time.setError("");
            time.setText(R.string.past);
            return;
        }
        a.sound = sound.sound;
        a.vibration = sound.vibration;
        a.on = true;
        a.lastRang = 0;
        sound.remember();
        app.saveReminder(a, sheet::dismiss);
    }
}
