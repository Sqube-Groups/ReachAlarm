package com.sqube.reachalarm;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.TextStyle;
import java.util.Locale;

/** The page for one reminder: what, when, how often and how it sounds. A place is chosen on the map and comes back. */
final class ReminderForm {
    final Alarm a;
    private final MainActivity app;
    private final BottomSheetDialog sheet;
    private final View form;
    private final EditText what;
    private final MaterialButton place, date, time, sound, clockPlace;
    private final TextView next;
    private final ViewGroup days;
    private boolean ready;

    ReminderForm(MainActivity app, Alarm a) {
        this.app = app;
        this.a = a;
        sheet = new BottomSheetDialog(app);
        form = LayoutInflater.from(app).inflate(R.layout.form_reminder, null);
        what = form.findViewById(R.id.what);
        place = form.findViewById(R.id.place);
        date = form.findViewById(R.id.date);
        time = form.findViewById(R.id.time);
        sound = form.findViewById(R.id.sound_box);
        clockPlace = form.findViewById(R.id.clock_place);
        next = form.findViewById(R.id.next_ring);
        days = form.findViewById(R.id.days);

        ((TextView) form.findViewById(R.id.form_title)).setText(a.id == 0 ? R.string.new_reminder : R.string.edit_reminder);
        View delete = form.findViewById(R.id.form_delete);
        delete.setVisibility(a.id == 0 ? View.GONE : View.VISIBLE);
        delete.setOnClickListener(v -> app.askDelete(a, sheet::dismiss));
        what.setText(a.text);

        MaterialButtonToggleGroup kind = form.findViewById(R.id.kind), every = form.findViewById(R.id.every);
        kind.check(a.kind == Alarm.ARRIVE ? R.id.arrive : a.kind == Alarm.LEAVE ? R.id.leave : R.id.at_time);
        kind.addOnButtonCheckedListener((g, id, on) -> {
            if (!on) return;
            boolean clock = a.kind == Alarm.TIME;
            a.kind = id == R.id.arrive ? Alarm.ARRIVE : id == R.id.leave ? Alarm.LEAVE : Alarm.TIME;
            if (clock != (a.kind == Alarm.TIME)) {
                a.date = null; // "today" for a clock, "any day" for a place
                if (a.kind != Alarm.TIME) a.time = null;
                else a.place = ""; // back to the phone's own clock
                if (a.every == Alarm.MONTHLY) every.check(R.id.once);
            }
            render();
        });
        every.check(new int[]{R.id.once, R.id.daily, R.id.weekly, R.id.monthly}[a.every]);
        every.addOnButtonCheckedListener((g, id, on) -> {
            if (!on) return;
            a.every = id == R.id.daily ? Alarm.DAILY : id == R.id.weekly ? Alarm.WEEKLY
                    : id == R.id.monthly ? Alarm.MONTHLY : Alarm.ONCE;
            if (a.every == Alarm.WEEKLY && a.days == 0) a.days = Alarm.WEEKDAYS;
            if (a.every == Alarm.DAILY || a.every == Alarm.WEEKLY || a.kind != Alarm.TIME) a.date = null;
            render();
        });
        for (int i = 0; i < 7; i++) {
            MaterialButton b = (MaterialButton) days.getChildAt(i);
            DayOfWeek d = DayOfWeek.of(i + 1);
            int bit = 1 << i;
            b.setText(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()));
            b.setContentDescription(d.getDisplayName(TextStyle.FULL, Locale.getDefault()));
            b.setChecked((a.days & bit) != 0);
            b.addOnCheckedChangeListener((x, on) -> {
                a.days = on ? a.days | bit : a.days & ~bit;
                renderNext();
            });
        }
        place.setOnClickListener(v -> pickPlace());
        clockPlace.setOnClickListener(v -> {
            if (a.place.isEmpty()) {
                pickPlace();
                return;
            }
            new MaterialAlertDialogBuilder(app).setTitle(R.string.clock_label).setItems(new String[]{
                    app.getString(R.string.clock_phone), app.getString(R.string.clock_pick)}, (d, i) -> {
                if (i == 1) {
                    pickPlace();
                    return;
                }
                a.place = "";
                render();
            }).show();
        });
        date.setOnClickListener(v -> pickDate());
        time.setOnClickListener(v -> pickTime(null));
        sound.setOnClickListener(v -> app.showSound(a.sound, a.vibration, (s, vibration) -> {
            a.sound = s;
            a.vibration = vibration;
            renderSound();
        }));
        form.findViewById(R.id.save).setOnClickListener(v -> save());
        ready = true;
        render();
        renderSound();

        sheet.setContentView(form);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        // Dragging would lose a half-filled form, and fights with scrolling.
        sheet.getBehavior().setDraggable(false);
    }

    void show() {
        render();
        sheet.show();
    }

    private void pickPlace() {
        a.text = what.getText().toString().trim();
        sheet.dismiss(); // opens again with everything still filled in
        app.pick(this);
    }

    /** The map answers here. */
    void placed(String name, double lat, double lng, int radius) {
        a.place = name;
        a.lat = lat;
        a.lng = lng;
        a.radius = radius;
    }

    private void render() {
        if (!ready) return;
        boolean clock = a.kind == Alarm.TIME;
        if (clock && a.date == null && (a.every == Alarm.ONCE || a.every == Alarm.MONTHLY)) a.date = LocalDate.now(a.zone());
        show(place, !clock);
        place.setText(a.place.isEmpty() ? app.getString(R.string.choose_place)
                : app.getString(R.string.place_within, a.place, Text.distance(app, a.radius)));
        show(form.findViewById(R.id.monthly), clock);
        ((TextView) form.findViewById(R.id.daily)).setText(clock ? R.string.daily : R.string.every_time);
        show(days, a.every == Alarm.WEEKLY);
        for (int i = 0; i < 7; i++) ((MaterialButton) days.getChildAt(i)).setChecked((a.days >> i & 1) == 1);

        boolean dated = a.every == Alarm.ONCE || a.every == Alarm.MONTHLY;
        // A clock needs a time first. A place only has one after a day was chosen or when it repeats.
        boolean timed = clock || a.repeats() || a.date != null;
        show(date, dated);
        show(time, timed);
        show(form.findViewById(R.id.gap), dated && timed);
        date.setText(a.date == null ? app.getString(R.string.any_day) : Text.nearDay(app, a.date, a.zone()));
        time.setText(a.time == null ? app.getString(clock ? R.string.choose_time : R.string.any_time)
                : clock ? Text.clock(app, a.time) : app.getString(R.string.after_clock, Text.clock(app, a.time)));
        show(form.findViewById(R.id.clock_label), clock);
        show(clockPlace, clock);
        clockPlace.setText(a.place.isEmpty() ? app.getString(R.string.clock_phone)
                : app.getString(R.string.clock_at, a.place, Text.zone(a.zone())));
        renderNext();
    }

    private static void show(View v, boolean on) { v.setVisibility(on ? View.VISIBLE : View.GONE); }

    private void renderNext() {
        next.setTextColor(app.getColor(R.color.text_dim));
        if (a.every == Alarm.WEEKLY && a.days == 0) {
            problem(R.string.choose_days);
            return;
        }
        long at = a.kind == Alarm.TIME ? a.nextTime(System.currentTimeMillis()) : 0;
        show(next, at > 0);
        if (at == 0) return;
        LocalDate d = Instant.ofEpochMilli(at).atZone(a.zone()).toLocalDate();
        next.setText(app.getString(R.string.next_ring, Text.nearDay(app, d, a.zone()),
                Text.in(app, at - System.currentTimeMillis())));
    }

    private void problem(int text) {
        show(next, true);
        next.setText(text);
        next.setTextColor(app.getColor(R.color.danger));
    }

    private void renderSound() { sound.setText(Sounds.line(app, a.sound, a.vibration)); }

    private void pickDate() {
        long today = LocalDate.now(a.zone()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        MaterialDatePicker.Builder<Long> b = MaterialDatePicker.Builder.datePicker()
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointForward.from(today)).build())
                .setSelection(a.date == null ? today : a.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli());
        if (a.kind != Alarm.TIME) b.setNegativeButtonText(R.string.any_day);
        MaterialDatePicker<Long> p = b.build();
        p.addOnPositiveButtonClickListener(ms -> {
            a.date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate();
            render();
        });
        if (a.kind != Alarm.TIME) p.addOnNegativeButtonClickListener(v -> {
            a.date = null;
            a.time = null;
            render();
        });
        p.show(app.getSupportFragmentManager(), "date");
    }

    private void pickTime(Runnable then) {
        ZoneId zone = a.zone();
        LocalTime t = a.time == null ? LocalTime.now(zone).plusHours(1).withMinute(0) : a.time;
        MaterialTimePicker.Builder b = new MaterialTimePicker.Builder()
                .setTimeFormat(android.text.format.DateFormat.is24HourFormat(app) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(t.getHour()).setMinute(t.getMinute());
        if (a.kind != Alarm.TIME) b.setNegativeButtonText(R.string.any_time);
        MaterialTimePicker p = b.build();
        p.addOnPositiveButtonClickListener(v -> {
            a.time = LocalTime.of(p.getHour(), p.getMinute());
            // "Today, 7 am" chosen at 9 am can only mean tomorrow.
            if (a.kind == Alarm.TIME && a.every == Alarm.ONCE && LocalDate.now(zone).equals(a.date)
                    && !a.time.isAfter(LocalTime.now(zone))) a.date = a.date.plusDays(1);
            render();
            if (then != null) then.run();
        });
        if (a.kind != Alarm.TIME) p.addOnNegativeButtonClickListener(v -> {
            a.time = null;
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
        if (a.kind != Alarm.TIME && a.place.isEmpty()) {
            pickPlace();
            return;
        }
        if (a.kind == Alarm.TIME && a.time == null) {
            pickTime(this::save);
            return;
        }
        if (a.every == Alarm.WEEKLY && a.days == 0) {
            problem(R.string.choose_days);
            return;
        }
        long now = System.currentTimeMillis();
        if (a.kind == Alarm.TIME ? a.nextTime(now) == 0 : a.until() > 0 && a.until() <= now) {
            problem(R.string.past);
            return;
        }
        a.on = true;
        a.lastRang = 0;
        app.saveReminder(a, sheet::dismiss);
    }
}
