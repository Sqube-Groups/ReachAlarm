package com.sqube.reachalarm;

import android.content.res.ColorStateList;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** First page: what rings next, then every alarm, grouped by when or where it rings. */
final class Home {
    private static final int[] FILTERS = {R.id.f_all, R.id.f_repeat, R.id.f_places, R.id.f_trips};
    private static final int[] FILTER_NAMES = {R.string.filter_all, R.string.filter_repeat, R.string.filter_places,
            R.string.filter_trips};
    private static final List<Predicate<Alarm>> RULES = List.of(a -> true, Alarm::repeats,
            a -> a.kind == Alarm.ARRIVE || a.kind == Alarm.LEAVE, a -> a.kind == Alarm.TRAVEL);

    private final MainActivity app;
    private final LinearLayout list;
    private final ChipGroup filter;
    private final TextView empty, label, big, name;
    private final View hero;

    Home(MainActivity app) {
        this.app = app;
        list = app.findViewById(R.id.list);
        filter = app.findViewById(R.id.filter);
        empty = app.findViewById(R.id.empty);
        hero = app.findViewById(R.id.hero);
        label = app.findViewById(R.id.hero_label);
        big = app.findViewById(R.id.hero_big);
        name = app.findViewById(R.id.hero_name);
        filter.setOnCheckedStateChangeListener((g, ids) -> render());
        app.findViewById(R.id.add).setOnClickListener(v -> choose());
        app.findViewById(R.id.home_mic).setOnClickListener(v -> app.listen());
        app.findViewById(R.id.settings).setOnClickListener(v -> app.showSettings());
        Ads.attach(app.findViewById(R.id.ad_slot));
    }

    private void choose() {
        BottomSheetDialog sheet = new BottomSheetDialog(app);
        View v = app.getLayoutInflater().inflate(R.layout.sheet_new, null);
        v.findViewById(R.id.new_time).setOnClickListener(x -> {
            sheet.dismiss();
            app.newReminder(Alarm.TIME);
        });
        v.findViewById(R.id.new_place).setOnClickListener(x -> {
            sheet.dismiss();
            app.newReminder(Alarm.ARRIVE);
        });
        v.findViewById(R.id.new_trip).setOnClickListener(x -> {
            sheet.dismiss();
            app.openTrip(null);
        });
        sheet.setContentView(v);
        sheet.getBehavior().setSkipCollapsed(true);
        sheet.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        sheet.show();
    }

    void render() {
        List<Alarm> all = Alarm.all(app);
        long now = System.currentTimeMillis();
        renderHero(all, now);

        app.findViewById(R.id.filter_row).setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        Predicate<Alarm> rule = RULES.get(0);
        for (int i = 0; i < FILTERS.length; i++) {
            Chip chip = app.findViewById(FILTERS[i]);
            chip.setText(app.getString(FILTER_NAMES[i], (int) all.stream().filter(RULES.get(i)).count()));
            if (chip.isChecked()) rule = RULES.get(i);
        }

        List<Alarm> today = new ArrayList<>(), later = new ArrayList<>(), places = new ArrayList<>(),
                trips = new ArrayList<>(), off = new ArrayList<>();
        long midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (Alarm a : all) {
            if (!rule.test(a)) continue;
            long next = a.nextTime(now);
            boolean over = a.kind == Alarm.TIME ? next == 0 : a.until() > 0 && a.until() <= now;
            (a.kind == Alarm.TRAVEL ? trips : !a.on || over ? off : a.kind != Alarm.TIME ? places
                    : next < midnight ? today : later).add(a);
        }
        Comparator<Alarm> soonest = Comparator.comparingLong(a -> a.nextTime(now));
        today.sort(soonest);
        later.sort(soonest);

        list.removeAllViews();
        section(R.string.sec_today, today, now);
        section(R.string.sec_later, later, now);
        section(R.string.sec_places, places, now);
        section(R.string.sec_trips, trips, now);
        section(R.string.sec_off, off, now);
        empty.setVisibility(list.getChildCount() == 0 ? View.VISIBLE : View.GONE);
        empty.setText(all.isEmpty() ? R.string.alarms_none : R.string.filter_none);
    }

    /** The yellow board. Also called every second or so during a journey. */
    void renderHero(List<Alarm> all, long now) {
        hero.setOnClickListener(null);
        hero.setClickable(false);
        Alarm trip = TripService.active;
        if (trip != null) {
            Eta e = TripService.eta;
            label.setText(app.getString(R.string.trip_to, trip.place));
            boolean known = e != null && e.straight >= 0;
            big.setText(!known ? "…" : e.eta < 0 ? Text.distance(app, e.road) : Text.minutes(app, e.eta));
            name.setText(!known ? app.getString(R.string.finding_you) : TripService.lost() ? app.getString(R.string.no_signal)
                    : e.eta < 0 ? app.getString(R.string.live_unknown)
                    : app.getString(R.string.live_ring_in, Text.minutes(app, e.ringIn())));
            hero.setOnClickListener(v -> app.openTrip(trip));
            return;
        }
        Alarm next = null;
        int places = 0;
        for (Alarm a : all) {
            if (!a.on || a.kind == Alarm.TRAVEL) continue;
            if (a.kind != Alarm.TIME) {
                if (a.until() == 0 || a.until() > now) places++;
            } else if (a.nextTime(now) > 0 && (next == null || a.nextTime(now) < next.nextTime(now))) {
                next = a;
            }
        }
        if (next != null) {
            Alarm a = next;
            long at = a.nextTime(now);
            LocalDate day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
            label.setText(app.getString(R.string.hero_next, Text.in(app, at - now)));
            big.setText(Text.clock(app, Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalTime()));
            name.setText(day.equals(LocalDate.now()) ? a.title()
                    : app.getString(R.string.hero_day, Text.nearDay(app, day, ZoneId.systemDefault()), a.title()));
            hero.setOnClickListener(v -> app.edit(a));
        } else if (places > 0) {
            label.setText(R.string.hero_watching);
            big.setText(app.getResources().getQuantityString(R.plurals.places, places, places));
            name.setText(R.string.hero_places_body);
        } else {
            label.setText(R.string.hero_idle);
            big.setText(R.string.hero_empty);
            name.setText(R.string.hero_empty_body);
        }
    }

    private void section(int title, List<Alarm> alarms, long now) {
        if (alarms.isEmpty()) return;
        TextView head = new TextView(app);
        head.setText(title);
        head.setTextSize(15);
        head.setTextColor(app.getColor(R.color.text_dim));
        head.setPadding(app.dp(4), app.dp(16), 0, app.dp(8));
        androidx.core.view.ViewCompat.setAccessibilityHeading(head, true); // screen readers jump between groups
        list.addView(head);
        for (Alarm a : alarms) list.addView(row(a, title == R.string.sec_off, title == R.string.sec_later, now));
    }

    private View row(Alarm a, boolean off, boolean later, long now) {
        View row = app.getLayoutInflater().inflate(R.layout.row_alarm, list, false);
        boolean travel = a.kind == Alarm.TRAVEL;
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(travel ? R.drawable.ic_train
                : a.kind == Alarm.ARRIVE ? R.drawable.ic_arrive : a.kind == Alarm.LEAVE ? R.drawable.ic_leave : R.drawable.ic_alarm);
        TextView title = row.findViewById(R.id.name), when = row.findViewById(R.id.when), repeats = row.findViewById(R.id.repeats);
        title.setText(a.title());
        String line = Text.where(app, a);
        // "Every day" needs no date; for chosen days it saves counting.
        if (later && a.repeats() && a.every != Alarm.DAILY) line = app.getString(R.string.often_next, line,
                Text.nearDay(app, Instant.ofEpochMilli(a.nextTime(now)).atZone(a.zone()).toLocalDate(), a.zone()));
        when.setText(line);
        repeats.setVisibility(a.repeats() ? View.VISIBLE : View.GONE);
        if (a.repeats()) {
            repeats.setText(Text.every(app, a));
            repeats.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_repeat_small, 0, 0, 0);
            int color = app.getColor(off ? R.color.text_dim : R.color.accent_text);
            repeats.setTextColor(color);
            repeats.setCompoundDrawableTintList(ColorStateList.valueOf(color));
        }
        if (off) title.setTextColor(app.getColor(R.color.text_dim));

        MaterialSwitch on = row.findViewById(R.id.on);
        MaterialButton go = row.findViewById(R.id.go);
        on.setVisibility(travel ? View.GONE : View.VISIBLE);
        go.setVisibility(travel ? View.VISIBLE : View.GONE);
        boolean running = TripService.active != null && TripService.active.id == a.id;
        go.setText(running ? R.string.stop : R.string.start_short);
        go.setOnClickListener(v -> {
            if (running) app.stopTrip();
            else app.startTrip(a);
        });
        on.setChecked(a.on && !off);
        on.setContentDescription(a.title());
        on.setOnCheckedChangeListener((b, is) -> {
            boolean over = is && (a.kind == Alarm.TIME ? a.nextTime(System.currentTimeMillis()) == 0
                    : a.until() > 0 && a.until() <= System.currentTimeMillis());
            if (over) { // needs a new day first
                b.setChecked(false);
                app.edit(a);
                return;
            }
            a.on = is;
            Alarm.put(app, a);
            Reminders.arm(app, a, false);
            list.postDelayed(this::render, 250); // after the switch has moved
        });
        row.setOnClickListener(v -> app.edit(a));
        View more = row.findViewById(R.id.more);
        more.setContentDescription(app.getString(R.string.more_for, a.title()));
        more.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(app, more);
            menu.getMenu().add(0, 0, 0, travel ? R.string.open : R.string.edit);
            menu.getMenu().add(0, 1, 1, R.string.delete);
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 0) app.edit(a);
                else app.askDelete(a, () -> {});
                return true;
            });
            menu.show();
        });
        return row;
    }
}
