package com.sqube.reachalarm;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.PointF;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.location.LocationListenerCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdate;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.FillLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.Point;
import org.maplibre.geojson.Polygon;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** The list of alarms, and the map behind it: for journeys, and for choosing the place of a reminder. */
public class MainActivity extends AppCompatActivity {
    private static final String STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty";
    private static final String STYLE_DARK = "https://tiles.openfreemap.org/styles/dark";
    private static final String ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/";
    private static final String STYLE_SATELLITE = "{\"version\":8,\"sources\":{"
            + raster("sat", "World_Imagery", "Imagery © Esri, Maxar, Earthstar Geographics") + ","
            + raster("names", "Reference/World_Boundaries_and_Places", "© Esri")
            + "},\"layers\":[{\"id\":\"sat\",\"type\":\"raster\",\"source\":\"sat\"},"
            + "{\"id\":\"names\",\"type\":\"raster\",\"source\":\"names\"}]}";

    private static final String STYLE_TERRAIN = "{\"version\":8,\"sources\":{"
            + raster("topo", "World_Topo_Map", "© Esri and contributors")
            + "},\"layers\":[{\"id\":\"topo\",\"type\":\"raster\",\"source\":\"topo\"}]}";

    // Slider stops: fine steps for small values, coarse for large ones.
    static final int[] MINUTES = {1, 2, 3, 5, 7, 10, 12, 15, 20, 25, 30, 35, 40, 45, 60, 75, 90, 120};
    static final int[] METRES = {300, 500, 750, 1000, 1500, 2000, 2500, 3000, 4000, 5000, 6000, 8000, 10000, 15000,
            20000, 30000, 40000, 50000};
    static final int[] RADII = {100, 150, 200, 250, 300, 400, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000, 7500,
            10000, 15000, 20000};
    private static final String[][] LANGUAGES = {{"", ""}, {"en-IN", "English"}, {"kn-IN", "ಕನ್ನಡ"}, {"hi-IN", "हिन्दी"},
            {"ta-IN", "தமிழ்"}, {"te-IN", "తెలుగు"}, {"ml-IN", "മലയാളം"}, {"mr-IN", "मराठी"}};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private Geocoder geocoder;
    private Support earlier;

    private MapView mapView;
    private MapLibreMap map;
    private GeoJsonSource meSource, areaSource, endSource;
    private View pin, pinShadow, bottom, searchCard, setup, live, plan;
    private TextView title, address, info, amountText, start;
    private Slider amount;
    private ImageButton star, clear;
    private EditText search;
    private LinearLayout results;

    private List<Place> saved;
    private double lat = 12.9716, lng = 77.5946, zoom = 11;
    private String name;
    private Place known; // name already known, no need to look it up
    private boolean byDistance;
    private ReminderForm picking; // waits for its place; null while planning a journey
    private int minutes = 10, metres = 2000, radius = 200;
    private Home home;
    private boolean mapWanted; // the map is in front
    private View homeView;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (p, key) -> {
        if ("alarms".equals(key)) home.render();
    };
    private final Runnable tick = new Runnable() { // "in 5 min" must not go stale
        @Override public void run() {
            home.render();
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000);
        }
    };

    private Location me;
    private Runnable stopLocating;
    private Roads road; // from the user to the pin
    private double roadLat, roadLng;
    private boolean overview; // whole journey on screen, so the pin means nothing
    private int padTop, padBottom, addressRequest, searchRequest;
    private boolean pinLifted, askedBattery;
    private boolean held; // only the panel moved the map, so the chosen point must not change

    private Runnable afterPermission;
    private Consumer<Uri> afterSong;
    private Consumer<String> afterTone;
    private ActivityResultLauncher<String[]> permission, song;
    private ActivityResultLauncher<Intent> voice, tone;

    private final Runnable lookup = this::lookupPoint;
    private final Runnable doSearch = this::runSearch;

    @Override protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        MapLibre.getInstance(this);
        setContentView(R.layout.activity_map);
        geocoder = new Geocoder(this, Locale.getDefault());
        registerResults();
        SharedPreferences prefs = Place.prefs(this);
        lat = Double.parseDouble(prefs.getString("v_lat", "12.9716"));
        lng = Double.parseDouble(prefs.getString("v_lng", "77.5946"));
        zoom = prefs.getFloat("v_zoom", 11);
        minutes = prefs.getInt("minutes", 10);
        metres = prefs.getInt("metres", 2000);
        byDistance = prefs.getBoolean("by_distance", false);
        saved = Place.load(this, "saved");
        bindViews();
        boolean first = !prefs.contains("v_lat");
        mapView.onCreate(state);
        mapView.getMapAsync(m -> onMapReady(m, first));
        render();
        if (state == null) handleShare(getIntent());
        finishPayment();
    }

    private void registerResults() {
        permission = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> {
            Runnable next = afterPermission;
            afterPermission = null;
            render();
            if (next != null) next.run();
        });
        song = registerForActivityResult(new ActivityResultContracts.OpenDocument(), u -> {
            if (u == null || afterSong == null) return;
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            afterSong.accept(u);
        });
        tone = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            if (r.getResultCode() != RESULT_OK || r.getData() == null || afterTone == null) return;
            @SuppressWarnings("deprecation") // the typed version needs API 33
            Uri u = r.getData().getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            afterTone.accept(u == null ? "" : u.equals(Settings.System.DEFAULT_ALARM_ALERT_URI) ? null : u.toString());
        });
        voice = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            ArrayList<String> said = r.getData() == null ? null
                    : r.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (said != null && !said.isEmpty()) understand(said.get(0));
        });
    }

    private void bindViews() {
        mapView = findViewById(R.id.map);
        pin = findViewById(R.id.pin);
        pinShadow = findViewById(R.id.pin_shadow);
        bottom = findViewById(R.id.bottom);
        searchCard = findViewById(R.id.search_card);
        setup = findViewById(R.id.setup);
        live = findViewById(R.id.live);
        plan = findViewById(R.id.plan);
        title = findViewById(R.id.title);
        address = findViewById(R.id.address);
        info = findViewById(R.id.info);
        amount = findViewById(R.id.amount);
        amountText = findViewById(R.id.amount_text);
        start = findViewById(R.id.start);
        star = findViewById(R.id.star);
        clear = findViewById(R.id.clear);
        search = findViewById(R.id.search);
        results = findViewById(R.id.results);
        homeView = findViewById(R.id.home);
        home = new Home(this);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) searchCard.getLayoutParams();
            lp.topMargin = b.top + dp(8);
            lp.leftMargin = b.left + dp(12);
            lp.rightMargin = b.right + dp(12);
            searchCard.setLayoutParams(lp);
            findViewById(R.id.panel_box).setPadding(b.left + dp(20), dp(20), b.right + dp(20), b.bottom + dp(16));
            homeView.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });
        View.OnLayoutChangeListener relayout = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || t != ot) v.post(this::placePin);
        };
        bottom.addOnLayoutChangeListener(relayout);
        findViewById(R.id.root).addOnLayoutChangeListener(relayout);

        MaterialButtonToggleGroup lead = findViewById(R.id.lead_kind);
        lead.check(byDistance ? R.id.by_distance : R.id.by_time);
        lead.addOnButtonCheckedListener((g, id, on) -> {
            if (!on) return;
            byDistance = id == R.id.by_distance;
            render();
        });
        findViewById(R.id.sound).setOnClickListener(v -> {
            SharedPreferences p = Place.prefs(this);
            showSound(p.getString("sound", null), p.getInt("vibration", Sounds.STRONG), (s, vibration) -> {});
        });
        findViewById(R.id.back).setOnClickListener(v -> back());
        amount.addOnChangeListener((s, value, user) -> {
            if (!user) return;
            int i = Math.round(value);
            if (picking != null) radius = RADII[i];
            else if (byDistance) metres = METRES[i];
            else minutes = MINUTES[i];
            renderAmount();
        });

        start.setOnClickListener(v -> onPrimary());
        findViewById(R.id.stop).setOnClickListener(v -> {
            stopTrip();
            showHome();
        });
        findViewById(R.id.locate).setOnClickListener(v -> {
            if (following()) showJourney();
            else locate(true);
        });
        findViewById(R.id.layers).setOnClickListener(this::showLayers);
        findViewById(R.id.mic).setOnClickListener(v -> listen());
        star.setOnClickListener(v -> toggleSaved());
        clear.setOnClickListener(v -> search.setText(""));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                findViewById(R.id.mic).setVisibility(s.length() > 0 ? View.GONE : View.VISIBLE);
                searchRequest++;
                handler.removeCallbacks(doSearch);
                if (s.toString().trim().length() < 2) showKnownPlaces();
                else handler.postDelayed(doSearch, 300);
            }
        });
        search.setOnFocusChangeListener((v, focused) -> {
            if (focused && search.length() == 0) showKnownPlaces();
        });
        search.setOnEditorActionListener((v, action, e) -> {
            handler.removeCallbacks(doSearch);
            String q = search.getText().toString().trim();
            if (q.length() < 2) return true;
            if (q.contains("://") || Voice.parse(q, LocalDateTime.now()).kind.equals("search")) runSearch();
            else understand(q); // typed sentences work like spoken ones
            return true;
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (!mapWanted) moveTaskToBack(true);
                else back();
            }
        });
    }

    // ---- Home and map ------------------------------------------------------------------------

    private void back() {
        if (search.hasFocus() || search.length() > 0) {
            closeSearch();
            return;
        }
        ReminderForm form = picking;
        showHome();
        if (form != null) form.show();
    }

    private void showHome() {
        closeSearch();
        picking = null;
        mapWanted = false;
        overview = false;
        homeView.animate().cancel();
        homeView.setVisibility(View.VISIBLE);
        homeView.animate().alpha(1).translationX(0).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        statusBar();
        home.render();
    }

    private void showMap() {
        render();
        homeView.animate().cancel();
        homeView.animate().alpha(0).translationX(-dp(48)).setDuration(180).setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> homeView.setVisibility(View.GONE)).start();
        statusBar();
        handler.removeCallbacks(lookup);
        handler.post(lookup);
    }

    /** Dark or light clock and battery icons, to suit what is behind them. */
    private void statusBar() {
        boolean night = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        boolean light = mapWanted ? Place.prefs(this).getString("map", "standard").matches("standard|terrain") : !night;
        WindowCompat.getInsetsController(getWindow(), mapView).setAppearanceLightStatusBars(light);
    }

    /** The journey page; with an alarm, set up as that one was. */
    void openTrip(Alarm a) {
        picking = null;
        mapWanted = true;
        if (a != null && TripService.active == null) {
            byDistance = a.metres > 0;
            if (byDistance) metres = a.metres;
            else minutes = a.minutes;
            leadButton();
            goTo(new Place(a.place, "", a.lat, a.lng));
        }
        showMap();
        if (following()) showJourney();
    }

    private void leadButton() {
        ((MaterialButtonToggleGroup) findViewById(R.id.lead_kind)).check(byDistance ? R.id.by_distance : R.id.by_time);
    }

    void startTrip(Alarm a) {
        ready(() -> {
            openTrip(a);
            begin(a);
        });
    }

    void stopTrip() {
        TripService.stop(this);
        overview = false;
        render();
        home.render();
    }

    /** Lets the user choose the place of a reminder; the form comes back afterwards. */
    void pick(ReminderForm form) {
        picking = form;
        mapWanted = true;
        radius = form.a.radius;
        overview = false;
        if (!form.a.place.isEmpty()) goTo(new Place(form.a.place, "", form.a.lat, form.a.lng));
        else if (map != null) map.moveCamera(under(lat, lng, zoom));
        showMap();
    }

    void edit(Alarm a) {
        if (a.kind == Alarm.TRAVEL) openTrip(a);
        else new ReminderForm(this, a).show();
    }

    void askDelete(Alarm a, Runnable then) {
        new MaterialAlertDialogBuilder(this).setTitle(getString(R.string.delete_ask, a.title()))
                .setPositiveButton(R.string.delete, (d, w) -> {
                    if (TripService.active != null && TripService.active.id == a.id) TripService.stop(this);
                    Reminders.disarm(this, a);
                    Alarm.delete(this, a.id);
                    then.run();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    // ---- Map -------------------------------------------------------------------------------

    private static String raster(String id, String service, String credit) {
        return "\"" + id + "\":{\"type\":\"raster\",\"tileSize\":256,\"maxzoom\":19,\"attribution\":\"" + credit
                + "\",\"tiles\":[\"" + ESRI + service + "/MapServer/tile/{z}/{y}/{x}\"]}";
    }

    private void onMapReady(MapLibreMap m, boolean first) {
        map = m;
        m.setMaxZoomPreference(20);
        m.getUiSettings().setLogoEnabled(false);
        placePin();
        m.moveCamera(under(lat, lng, zoom));
        applyStyle();
        m.addOnCameraMoveStartedListener(reason -> {
            if (reason != MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) return;
            held = false;
            handler.removeCallbacks(lookup);
            if (search.hasFocus()) closeSearch();
            if (following()) return;
            overview = false;
            known = null;
            name = null;
            title.setText(R.string.finding);
            address.setText("");
            liftPin(true);
        });
        m.addOnCameraMoveListener(this::readCamera);
        m.addOnCameraIdleListener(() -> {
            liftPin(false);
            if (following() || overview) return;
            readCamera();
            renderPlace();
            handler.removeCallbacks(lookup);
            handler.postDelayed(lookup, 250);
        });
        m.addOnMapClickListener(p -> {
            if (search.hasFocus()) closeSearch();
            else if (!following()) {
                held = false;
                known = null;
                name = null;
                overview = false;
                m.animateCamera(under(p.getLatitude(), p.getLongitude(), zoom), 300);
            }
            return true;
        });
        if (TripService.active != null) showJourney();
        else locate(first);
    }

    /** A journey is on screen: the pin stays put on its destination. */
    private boolean following() { return TripService.active != null && picking == null; }

    private void applyStyle() {
        String type = Place.prefs(this).getString("map", "standard");
        Style.Builder b = new Style.Builder();
        if (type.equals("satellite")) b.fromJson(STYLE_SATELLITE);
        else if (type.equals("terrain")) b.fromJson(STYLE_TERRAIN);
        else b.fromUri(type.equals("dark") ? STYLE_DARK : STYLE_LIGHT);
        meSource = areaSource = endSource = null;
        statusBar();
        map.setStyle(b, style -> {
            int accent = getColor(R.color.launcher_bg), edge = type.matches("standard|terrain") ? 0xFF1A1B1D : accent;
            Roadmap.improve(style, type);
            style.addSource(areaSource = new GeoJsonSource("area"));
            style.addSource(endSource = new GeoJsonSource("end"));
            style.addSource(meSource = new GeoJsonSource("me"));
            style.addLayer(new FillLayer("area", "area").withProperties(
                    PropertyFactory.fillColor(accent), PropertyFactory.fillOpacity(0.28f)));
            style.addLayer(new LineLayer("area-edge", "area").withProperties(
                    PropertyFactory.lineColor(edge), PropertyFactory.lineWidth(2f)));
            style.addLayer(dot("end", 9f, 0xFF1A1B1D));
            style.addLayer(dot("me", 7f, 0xFF1A73E8));
            renderMap();
        });
    }

    private static CircleLayer dot(String id, float size, int color) {
        return new CircleLayer(id, id).withProperties(PropertyFactory.circleRadius(size),
                PropertyFactory.circleColor(color), PropertyFactory.circleStrokeWidth(2.5f),
                PropertyFactory.circleStrokeColor(0xFFFFFFFF));
    }

    private void showLayers(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] keys = {"standard", "satellite", "terrain", "dark"};
        int[] names = {R.string.map_standard, R.string.map_satellite, R.string.map_terrain, R.string.map_dark};
        String now = Place.prefs(this).getString("map", "standard");
        for (int i = 0; i < keys.length; i++) {
            menu.getMenu().add(1, i, i, names[i]).setCheckable(true).setChecked(keys[i].equals(now));
        }
        menu.getMenu().setGroupCheckable(1, true, true);
        menu.setOnMenuItemClickListener(item -> {
            Place.prefs(this).edit().putString("map", keys[item.getItemId()]).apply();
            if (map != null) applyStyle();
            return true;
        });
        menu.show();
    }

    private void readCamera() {
        zoom = map.getCameraPosition().zoom;
        if (following() || overview) return;
        LatLng t = map.getProjection().fromScreenLocation(
                new PointF(mapView.getWidth() / 2f, (padTop + mapView.getHeight() - padBottom) / 2f));
        if (held && known == null) { // no rounding from screen pixels
            PointF p = map.getProjection().toScreenLocation(new LatLng(lat, lng)), q = map.getProjection().toScreenLocation(t);
            if (Math.hypot(p.x - q.x, p.y - q.y) < 3) return;
        }
        lat = t.getLatitude();
        lng = t.getLongitude();
        if (known != null && known.isAt(lat, lng)) {
            lat = known.lat;
            lng = known.lng;
        }
        renderMap();
    }

    private CameraUpdate under(double la, double ln, double z) {
        return CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder(map.getCameraPosition())
                .target(new LatLng(la, ln)).zoom(z).padding(0, padTop, 0, padBottom).build());
    }

    private void placePin() {
        int h = findViewById(R.id.root).getHeight();
        if (h == 0) return;
        padTop = searchCard.getTop() + dp(52);
        padBottom = h - (bottom.getTop() + findViewById(R.id.panel).getTop());
        float y = (padTop - padBottom) / 2f;
        pinShadow.setTranslationY(y);
        pin.setTag(y - pin.getHeight() / 2f + dp(2));
        pin.animate().cancel();
        pin.setTranslationY((float) pin.getTag());
        pinLifted = false;
        if (map == null) return;
        map.getUiSettings().setAttributionMargins(dp(12), 0, 0, padBottom + dp(8)); // must stay visible
        map.getUiSettings().setCompassMargins(0, padTop + dp(12), dp(16), 0);
        if (following()) showJourney();
        else if (!overview) {
            held = true;
            map.moveCamera(under(lat, lng, zoom));
        }
    }

    private void liftPin(boolean up) {
        if (pinLifted == up || pin.getTag() == null) return;
        pinLifted = up;
        float base = (float) pin.getTag();
        pin.animate().translationY(up ? base - dp(12) : base).setDuration(up ? 140 : 260)
                .setInterpolator(up ? new DecelerateInterpolator() : new OvershootInterpolator(2f)).start();
        pinShadow.animate().scaleX(up ? 0.6f : 1f).scaleY(up ? 0.6f : 1f).setDuration(160).start();
    }

    private void goTo(Place p) {
        known = p;
        name = p.name;
        overview = false;
        lat = p.lat;
        lng = p.lng;
        renderPlace();
        address.setText(p.detail);
        renderMap();
        if (map != null) map.animateCamera(under(p.lat, p.lng, Math.max(zoom, 14.5)), 900);
    }

    /** You and the destination, both on screen. */
    private void showJourney() {
        Alarm a = TripService.active;
        if (a == null || map == null) return;
        overview = true;
        Location l = TripService.last != null ? TripService.last : me;
        if (l == null || Eta.metres(l.getLatitude(), l.getLongitude(), a.lat, a.lng) < 60) {
            map.animateCamera(under(a.lat, a.lng, 15), 600);
            return;
        }
        // Fit both points between the search bar and the panel. At zoom 0 the world is 512 dp wide.
        float density = getResources().getDisplayMetrics().density;
        double wide = Math.max(1, mapView.getWidth() / density - 160);
        double tall = Math.max(1, (mapView.getHeight() - padTop - padBottom) / density - 72);
        double dx = Math.abs(l.getLongitude() - a.lng) / 360, dy = Math.abs(mercator(l.getLatitude()) - mercator(a.lat));
        double z = Math.log(Math.min(wide / 512 / Math.max(dx, 1e-9), tall / 512 / Math.max(dy, 1e-9))) / Math.log(2);
        double middle = Math.toDegrees(2 * Math.atan(Math.exp(
                Math.PI * (mercator(l.getLatitude()) + mercator(a.lat)))) - Math.PI / 2);
        map.animateCamera(under(middle, (l.getLongitude() + a.lng) / 2, Math.max(1, Math.min(16, z))), 700);
    }

    /** Height on the map as a share of the world, 0 at the equator. */
    private static double mercator(double latitude) {
        return Math.log(Math.tan(Math.PI / 4 + Math.toRadians(latitude) / 2)) / (2 * Math.PI);
    }

    private void renderMap() {
        if (meSource == null) return;
        Location l = following() && TripService.last != null ? TripService.last : me;
        meSource.setGeoJson(l == null ? none() : FeatureCollection.fromFeature(
                Feature.fromGeometry(Point.fromLngLat(l.getLongitude(), l.getLatitude()))));
        Alarm a = following() ? TripService.active : null;
        endSource.setGeoJson(a == null ? none() : FeatureCollection.fromFeature(
                Feature.fromGeometry(Point.fromLngLat(a.lng, a.lat))));
        double size = a != null ? a.metres : picking != null ? picking.a.kind == Alarm.TIME ? 0 : radius : byDistance ? metres : 0;
        areaSource.setGeoJson(size == 0 ? none() : FeatureCollection.fromFeature(Feature.fromGeometry(
                a != null ? circle(a.lat, a.lng, size) : circle(lat, lng, size))));
    }

    private static FeatureCollection none() { return FeatureCollection.fromFeatures(new Feature[0]); }

    private static Polygon circle(double la, double ln, double metres) {
        List<Point> ring = new ArrayList<>();
        for (int i = 0; i <= 64; i++) {
            double t = 2 * Math.PI * i / 64;
            ring.add(Point.fromLngLat(ln + metres * Math.cos(t) / 111195 / Math.cos(Math.toRadians(la)),
                    la + metres * Math.sin(t) / 111195));
        }
        return Polygon.fromLngLats(Collections.singletonList(ring));
    }

    // ---- What is on screen --------------------------------------------------------------------

    private void render() {
        boolean on = following();
        live.setVisibility(on ? View.VISIBLE : View.GONE);
        plan.setVisibility(on ? View.GONE : View.VISIBLE);
        start.setVisibility(on ? View.GONE : View.VISIBLE);
        findViewById(R.id.stop).setVisibility(on ? View.VISIBLE : View.GONE);
        pin.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        pinShadow.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        boolean reminder = picking != null;
        findViewById(R.id.lead_kind).setVisibility(reminder ? View.GONE : View.VISIBLE);
        findViewById(R.id.sound).setVisibility(reminder ? View.GONE : View.VISIBLE);
        findViewById(R.id.amount_row).setVisibility(reminder && picking.a.kind == Alarm.TIME ? View.GONE : View.VISIBLE);
        start.setText(reminder ? R.string.use_place : R.string.start);
        amount.setValue(index(reminder ? RADII : byDistance ? METRES : MINUTES, reminder ? radius : byDistance ? metres : minutes));
        renderSetup();
        renderSound();
        renderPlace();
        renderAmount();
        if (on) renderLive();
    }

    private static int index(int[] steps, int value) {
        int best = 0;
        for (int i = 0; i < steps.length; i++) if (Math.abs(steps[i] - value) < Math.abs(steps[best] - value)) best = i;
        return best;
    }

    private void renderPlace() {
        title.setText(name == null ? getString(R.string.dropped_pin) : name);
        boolean is = savedHere() != null;
        star.setImageResource(is ? R.drawable.ic_star_on : R.drawable.ic_star);
        star.setContentDescription(getString(is ? R.string.unsave_place : R.string.save_place));
    }

    private void renderAmount() {
        amountText.setText(picking != null ? getString(R.string.radius_text, Text.distance(this, radius))
                : getString(R.string.lead_before, byDistance ? Text.distance(this, metres) : Text.minutes(this, minutes * 60)));
        renderInfo();
        renderMap();
    }

    private void renderInfo() {
        info.setTextColor(getColor(R.color.text_dim));
        if (picking != null) {
            int kind = picking.a.kind;
            info.setText(kind == Alarm.TIME ? getString(R.string.info_time, Text.zone(Zones.at(lat, lng)))
                    : getString(kind == Alarm.ARRIVE ? R.string.info_radius_arrive : R.string.info_radius_leave,
                    Text.distance(this, radius)));
            return;
        }
        if (me == null) {
            info.setText("");
            return;
        }
        double straight = Eta.metres(me.getLatitude(), me.getLongitude(), lat, lng);
        boolean fresh = road != null && Eta.metres(roadLat, roadLng, lat, lng) < 100;
        if (straight <= tooClose()) {
            info.setText(getString(R.string.info_inside, Text.distance(this, tooClose())));
            info.setTextColor(getColor(R.color.danger));
        } else if (!fresh) {
            info.setText(getString(R.string.info_straight, Text.distance(this, straight)));
        } else {
            boolean soon = !byDistance && road.seconds < minutes * 60;
            info.setText(getString(soon ? R.string.info_near : R.string.info_road,
                    Text.distance(this, road.metres), Text.minutes(this, road.seconds)));
        }
    }

    private double tooClose() { return byDistance ? metres : Eta.HERE_METRES; }

    private void renderLive() {
        Alarm a = TripService.active;
        Eta e = TripService.eta;
        if (a == null || e == null) return;
        ((TextView) findViewById(R.id.live_place)).setText(getString(R.string.trip_to, a.place));
        TextView big = findViewById(R.id.live_big), detail = findViewById(R.id.live_detail), ring = findViewById(R.id.live_ring);
        String lead = getString(R.string.live_ring, Text.lead(this, a));
        ring.setText(lead);
        if (e.straight < 0) {
            big.setText("…");
            detail.setText(R.string.finding_you);
        } else if (TripService.lost()) {
            big.setText(e.eta < 0 ? Text.distance(this, e.road) : Text.minutes(this, e.eta));
            detail.setText(R.string.no_signal);
        } else if (e.eta < 0) {
            big.setText(Text.distance(this, e.road));
            detail.setText(R.string.live_unknown);
        } else {
            big.setText(Text.minutes(this, e.eta));
            detail.setText(getString(R.string.live_detail, Text.distance(this, e.road), Math.round(e.speed * 3.6),
                    Text.arrival(this, System.currentTimeMillis() + (long) (e.eta * 1000), a.lat, a.lng)));
            ring.setText(getString(R.string.live_ring_in, Text.minutes(this, e.ringIn())));
        }
        renderMap();
    }

    // ---- Location ------------------------------------------------------------------------------

    private boolean has(String p) { return ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED; }

    private boolean hasLocation() { return has(Manifest.permission.ACCESS_FINE_LOCATION); }

    @SuppressLint("MissingPermission") // checked by hasLocation()
    private void locate(boolean go) {
        if (!hasLocation()) {
            if (go) askLocation(() -> {
                if (hasLocation()) locate(true);
                else message(R.string.need_location);
            });
            return;
        }
        if (!Reminders.locationOn(this)) {
            if (go) locationOff();
            return;
        }
        if (stopLocating != null) stopLocating.run();
        LocationManager lm = getSystemService(LocationManager.class);
        boolean[] moved = {false};
        Consumer<Location> onFix = l -> {
            if (l == null || stopLocating == null) return;
            if (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos() > 30_000_000_000L) return;
            boolean fresh = me == null || l.getElapsedRealtimeNanos() - me.getElapsedRealtimeNanos() > 20_000_000_000L;
            if (!fresh && l.getAccuracy() > me.getAccuracy()) return; // GPS and network take turns; keep the sharper
            me = l;
            if (go && !following() && (!moved[0] || known == null)) {
                goTo(new Place(null, "", l.getLatitude(), l.getLongitude()));
                known = null;
                moved[0] = true;
            }
            renderInfo();
            renderMap();
            if (l.getAccuracy() <= 15) stopLocating.run();
        };
        LocationListenerCompat raw = onFix::accept;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            if (lm.getAllProviders().contains(p)) lm.requestLocationUpdates(p, 1000, 0, raw, Looper.getMainLooper());
        }
        FusedLocationProviderClient fused = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
                == ConnectionResult.SUCCESS ? LocationServices.getFusedLocationProviderClient(this) : null;
        LocationCallback callback = new LocationCallback() {
            @Override public void onLocationResult(LocationResult r) { onFix.accept(r.getLastLocation()); }
        };
        if (fused != null) {
            fused.requestLocationUpdates(new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000)
                    .setWaitForAccurateLocation(false).build(), callback, Looper.getMainLooper());
        }
        Runnable timeout = () -> {
            if (stopLocating != null) stopLocating.run();
            if (go && me == null) message(R.string.no_fix);
        };
        stopLocating = () -> {
            stopLocating = null;
            handler.removeCallbacks(timeout);
            lm.removeUpdates(raw);
            if (fused != null) fused.removeLocationUpdates(callback);
            handler.removeCallbacks(lookup);
            handler.post(lookup);
        };
        handler.postDelayed(timeout, 25_000);
    }

    private void locationOff() {
        Snackbar.make(findViewById(R.id.root), R.string.location_off, Snackbar.LENGTH_LONG).setAnchorView(mapWanted ? R.id.panel : R.id.home_bar)
                .setAction(R.string.settings, v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .show();
    }

    // ---- Permissions ---------------------------------------------------------------------------

    private void askLocation(Runnable next) {
        List<String> want = new ArrayList<>(List.of(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION));
        if (Build.VERSION.SDK_INT >= 33) want.add(Manifest.permission.POST_NOTIFICATIONS);
        afterPermission = next;
        permission.launch(want.toArray(new String[0]));
    }

    private boolean canNotify() { return getSystemService(NotificationManager.class).areNotificationsEnabled(); }

    /** One missing permission at a time, in plain words. */
    private void renderSetup() {
        int head, body;
        Runnable fix;
        boolean coarse = has(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (!hasLocation()) {
            head = coarse ? R.string.setup_precise : R.string.setup_location;
            body = coarse ? R.string.setup_precise_body : R.string.setup_location_body;
            fix = () -> askLocation(() -> {
                if (hasLocation()) locate(true);
                else if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) appSettings();
            });
        } else if (!canNotify()) {
            head = R.string.setup_notify;
            body = R.string.setup_notify_body;
            fix = () -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        } else if (Build.VERSION.SDK_INT >= 34 && !getSystemService(NotificationManager.class).canUseFullScreenIntent()) {
            head = R.string.setup_full;
            body = R.string.setup_full_body;
            fix = () -> startActivity(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:" + getPackageName())));
        } else {
            setup.setVisibility(View.GONE);
            return;
        }
        setup.setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.setup_title)).setText(head);
        ((TextView) findViewById(R.id.setup_body)).setText(body);
        findViewById(R.id.setup_open).setOnClickListener(v -> fix.run());
    }

    private void appSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    /** Runs once everything an alarm needs is allowed. */
    private void ready(Runnable next) {
        if (!hasLocation() || !canNotify()) {
            askLocation(() -> {
                if (hasLocation() && canNotify()) ready(next);
                else message(hasLocation() ? R.string.setup_notify_body : R.string.need_location);
            });
            return;
        }
        if (!Reminders.locationOn(this)) {
            locationOff();
            return;
        }
        next.run();
    }

    /** Google Play doesn't let an alarm app ask for this directly, so we show the way to the phone's own switch. */
    private void askBattery() {
        if (askedBattery || getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())
                || Place.prefs(this).getBoolean("battery_asked", false)) return;
        askedBattery = true;
        Place.prefs(this).edit().putBoolean("battery_asked", true).apply();
        new MaterialAlertDialogBuilder(this).setTitle(R.string.battery_title).setMessage(R.string.battery_body)
                .setPositiveButton(R.string.open_settings, (d, w) -> appSettings())
                .setNegativeButton(R.string.not_now, null).show();
    }

    // ---- Names and search ----------------------------------------------------------------------

    /** Address and road distance of the pin. */
    @SuppressWarnings("deprecation") // the async variant needs API 33
    private void lookupPoint() {
        if (following() || overview) return;
        int request = ++addressRequest;
        double la = lat, ln = lng;
        Location from = me;
        boolean wantName = known == null || known.name == null;
        if (wantName || known.detail.isEmpty()) net.execute(() -> {
            String found = null, full = "";
            try {
                List<Address> list = geocoder.getFromLocation(la, ln, 1);
                if (list != null && !list.isEmpty()) {
                    found = Search.shortName(list.get(0));
                    if (list.get(0).getMaxAddressLineIndex() >= 0) full = list.get(0).getAddressLine(0);
                }
            } catch (IOException | IllegalArgumentException e) {
                Log.i("Map", "No address"); // offline: the point alone is fine
            }
            String n = found, line = full;
            handler.post(() -> {
                if (request != addressRequest) return;
                if (wantName) name = n;
                renderPlace();
                address.setText(line);
            });
        });
        if (from == null || picking != null) return;
        net.execute(() -> {
            try {
                Roads r = Roads.between(from.getLatitude(), from.getLongitude(), la, ln);
                handler.post(() -> {
                    if (request != addressRequest) return;
                    road = r;
                    roadLat = la;
                    roadLng = ln;
                    renderInfo();
                });
            } catch (IOException e) {
                Log.i("Map", "No road distance");
            }
        });
    }

    private void runSearch() {
        String q = search.getText().toString().trim();
        find(q, (list, failed) -> showResults(list, failed ? R.string.search_failed
                : q.contains("://") ? R.string.link_failed : R.string.no_results, false));
    }

    private interface Found { void run(List<Place> list, boolean failed); }

    private void find(String q, Found then) {
        int request = ++searchRequest;
        double la = me != null ? me.getLatitude() : lat, ln = me != null ? me.getLongitude() : lng;
        net.execute(() -> {
            List<Place> found = new ArrayList<>();
            boolean failed = false;
            try {
                found = Search.run(geocoder, q, la, ln);
            } catch (IOException | IllegalArgumentException e) {
                failed = true;
            }
            List<Place> list = found;
            boolean f = failed;
            handler.post(() -> {
                if (request == searchRequest) then.run(list, f);
            });
        });
    }

    /** Saved places first, then recent ones. */
    private void showKnownPlaces() {
        if (!search.hasFocus()) {
            showResults(null, 0, false);
            return;
        }
        List<Place> list = new ArrayList<>(saved);
        for (Place p : Place.load(this, "recent")) {
            boolean have = false;
            for (Place s : saved) have |= s.isAt(p.lat, p.lng);
            if (!have) list.add(p);
        }
        showResults(list.isEmpty() ? null : list, 0, true);
    }

    private void showResults(List<Place> list, int emptyText, boolean mine) {
        results.removeAllViews();
        results.setVisibility(list == null ? View.GONE : View.VISIBLE);
        if (list == null) return;
        if (list.isEmpty()) {
            TextView t = new TextView(this);
            t.setText(emptyText);
            t.setTextColor(getColor(R.color.text_dim));
            t.setTextSize(15);
            t.setPadding(dp(52), dp(12), dp(16), dp(12));
            results.addView(t);
        }
        for (int i = 0; i < Math.min(7, list.size()); i++) {
            Place p = list.get(i);
            View row = getLayoutInflater().inflate(R.layout.row_result, results, false);
            ((TextView) row.findViewById(R.id.row_title)).setText(p.name);
            TextView sub = row.findViewById(R.id.row_sub);
            sub.setText(p.detail);
            sub.setVisibility(p.detail.isEmpty() || mine ? View.GONE : View.VISIBLE);
            if (mine) {
                boolean fav = i < saved.size();
                ((ImageView) row.findViewById(R.id.row_icon)).setImageResource(fav ? R.drawable.ic_star_on : R.drawable.ic_history);
                View delete = row.findViewById(R.id.row_delete);
                delete.setVisibility(View.VISIBLE);
                delete.setContentDescription(getString(R.string.history_delete, p.name));
                delete.setOnClickListener(v -> {
                    List<Place> from = fav ? saved : Place.load(this, "recent");
                    from.removeIf(x -> x.isAt(p.lat, p.lng));
                    Place.store(this, fav ? "saved" : "recent", from);
                    showKnownPlaces();
                    renderPlace();
                });
            }
            row.setOnClickListener(v -> {
                closeSearch();
                goTo(mine ? new Place(p.name, "", p.lat, p.lng) : p);
            });
            results.addView(row);
        }
    }

    private void closeSearch() {
        search.clearFocus();
        search.setText("");
        showResults(null, 0, false);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    private Place savedHere() {
        for (Place p : saved) if (p.isAt(lat, lng)) return p;
        return null;
    }

    private void toggleSaved() {
        Place p = savedHere();
        if (p != null) {
            saved.remove(p);
            Place.store(this, "saved", saved);
            renderPlace();
            return;
        }
        EditText e = new EditText(this);
        e.setText(name);
        e.setSelectAllOnFocus(true);
        e.setSingleLine();
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        double la = lat, ln = lng;
        new MaterialAlertDialogBuilder(this).setTitle(R.string.save_place).setView(box)
                .setPositiveButton(R.string.done, (d, w) -> {
                    String n = e.getText().toString().trim();
                    saved.add(new Place(n.isEmpty() ? Place.format(la, ln) : n, "", la, ln));
                    Place.store(this, "saved", saved);
                    if (Eta.metres(la, ln, lat, lng) < 5 && !n.isEmpty()) name = n;
                    renderPlace();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    // ---- Voice and sharing -----------------------------------------------------------------------

    void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt));
        String language = Place.prefs(this).getString("language", "");
        if (!language.isEmpty()) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        try {
            voice.launch(i);
        } catch (ActivityNotFoundException e) {
            message(R.string.no_voice);
        }
    }

    /** Fills in the screen from a sentence. Nothing starts until the user taps the button. */
    void understand(String said) {
        Voice v = Voice.parse(said, LocalDateTime.now());
        Log.i("Voice", "Understood as " + v.kind);
        if (v.kind.equals("search")) {
            if (!mapWanted) openTrip(null);
            search.requestFocus();
            search.setText(v.place);
            search.setSelection(search.length());
            return;
        }
        closeSearch();
        boolean travel = v.kind.equals("travel");
        if (travel) {
            if (v.minutes > 0) minutes = MINUTES[index(MINUTES, v.minutes)];
            if (v.metres > 0) metres = METRES[index(METRES, v.metres)];
            if (v.minutes > 0 || v.metres > 0) byDistance = v.metres > 0;
            leadButton();
            openTrip(null);
        } else {
            Alarm a = blank(v.kind.equals("leave") ? Alarm.LEAVE : v.kind.equals("time") ? Alarm.TIME : Alarm.ARRIVE);
            a.text = v.text;
            a.date = v.date;
            a.time = v.time;
            a.every = v.every;
            a.days = v.days;
            ReminderForm form = new ReminderForm(this, a);
            if (v.place.isEmpty()) {
                form.show();
                return;
            }
            for (Place p : saved) {
                if (!p.name.equalsIgnoreCase(v.place)) continue;
                form.placed(p.name, p.lat, p.lng, a.radius);
                form.show();
                return;
            }
            pick(form);
        }
        if (v.place.isEmpty()) return;
        for (Place p : saved) {
            if (p.name.equalsIgnoreCase(v.place)) {
                goTo(p);
                return;
            }
        }
        find(v.place, (list, failed) -> {
            if (failed) message(R.string.search_failed);
            else if (list.isEmpty()) message(getString(R.string.heard_no_place, v.place));
            else {
                goTo(list.get(0));
                if (list.size() > 1) { // the first may be the wrong town: show the others too
                    search.requestFocus();
                    search.setText(v.place);
                    showResults(list, 0, false);
                    handler.removeCallbacks(doSearch);
                    getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
                }
            }
        });
    }

    private void handleShare(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        String text = i.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) return;
        text = text.replace('\n', ' ').trim();
        if (text.contains("://")) {
            if (!mapWanted) openTrip(null);
            search.requestFocus();
            search.setText(text);
        } else {
            understand(text);
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handleShare(i);
    }

    // ---- Alarms ----------------------------------------------------------------------------------

    private void onPrimary() {
        start.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (picking != null) {
            ReminderForm form = picking;
            form.placed(label(), lat, lng, radius);
            Place.addRecent(this, new Place(label(), "", lat, lng));
            showHome();
            form.show();
            return;
        }
        ready(() -> {
            if (me != null && Eta.metres(me.getLatitude(), me.getLongitude(), lat, lng) <= tooClose()) {
                message(getString(R.string.info_inside, Text.distance(this, tooClose())));
                return;
            }
            Alarm a = new Alarm();
            a.place = label();
            a.lat = lat;
            a.lng = lng;
            a.minutes = byDistance ? 0 : minutes;
            a.metres = byDistance ? metres : 0;
            for (Alarm old : Alarm.all(this)) { // same journey again: one entry in the list, not many
                if (old.kind == Alarm.TRAVEL && Eta.metres(old.lat, old.lng, lat, lng) < 50) a.id = old.id;
            }
            a.sound = Place.prefs(this).getString("sound", null);
            a.vibration = Place.prefs(this).getInt("vibration", Sounds.STRONG);
            Alarm.put(this, a);
            Place.addRecent(this, new Place(a.place, "", lat, lng));
            Place.prefs(this).edit().putInt("minutes", minutes).putInt("metres", metres)
                    .putBoolean("by_distance", byDistance).apply();
            begin(a);
        });
    }

    private String label() { return name == null ? Place.format(lat, lng) : name; }

    private void begin(Alarm a) {
        if (stopLocating != null) stopLocating.run();
        TripService.last = null;
        TripService.start(this, a.id);
        askBattery();
    }

    private Alarm blank(int kind) {
        Alarm a = new Alarm();
        a.kind = kind;
        a.sound = Place.prefs(this).getString("sound", null);
        a.vibration = Place.prefs(this).getInt("vibration", Sounds.STRONG);
        return a;
    }

    void newReminder(int kind) { new ReminderForm(this, blank(kind)).show(); }

    void saveReminder(Alarm a, Runnable saved) {
        Runnable save = () -> {
            if (a.kind != Alarm.TIME && !Reminders.allowed(this)) {
                askBackground(() -> saveReminder(a, saved));
                return;
            }
            Alarm.put(this, a);
            Reminders.arm(this, a, false);
            saved.run();
            message(R.string.saved_ok);
            askBattery();
        };
        if (a.kind != Alarm.TIME) ready(save);
        else if (canNotify()) save.run(); // a clock needs no location
        else if (Build.VERSION.SDK_INT >= 33) {
            afterPermission = () -> {
                if (canNotify()) save.run();
                else message(R.string.setup_notify_body);
            };
            permission.launch(new String[]{Manifest.permission.POST_NOTIFICATIONS});
        } else message(R.string.setup_notify_body);
    }

    @android.annotation.TargetApi(29)
    private void askBackground(Runnable next) {
        new MaterialAlertDialogBuilder(this).setTitle(R.string.background_title).setMessage(R.string.background_body)
                .setPositiveButton(R.string.continue_text, (d, w) -> {
                    afterPermission = () -> {
                        if (Reminders.allowed(this)) next.run();
                        else if (!shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                            appSettings();
                        }
                    };
                    permission.launch(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION});
                }).setNegativeButton(R.string.cancel, null).show();
    }

    // ---- Sound and settings --------------------------------------------------------------------

    interface SoundChosen { void run(String sound, int vibration); }

    void showSound(String sound, int vibration, SoundChosen then) {
        View v = getLayoutInflater().inflate(R.layout.form_sound, null);
        SoundForm f = new SoundForm(this, v, sound, vibration);
        new MaterialAlertDialogBuilder(this).setTitle(R.string.sound_title).setView(v)
                .setPositiveButton(R.string.done, null)
                .setOnDismissListener(d -> {
                    f.stop();
                    f.remember();
                    then.run(f.sound, f.vibration);
                    renderSound();
                }).show();
    }

    private void renderSound() {
        SharedPreferences p = Place.prefs(this);
        ((TextView) findViewById(R.id.sound)).setText(Sounds.line(this, p.getString("sound", null),
                p.getInt("vibration", Sounds.STRONG)));
    }

    void pickTone(String now, Consumer<String> then) {
        afterTone = then;
        Uri u = now == null ? Settings.System.DEFAULT_ALARM_ALERT_URI : SoundForm.uri(now);
        try {
            tone.launch(new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, getString(R.string.pick_tone))
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, u));
        } catch (ActivityNotFoundException e) {
            pickSong(s -> then.accept(s.toString()));
        }
    }

    void pickSong(Consumer<Uri> then) {
        afterSong = then;
        song.launch(new String[]{"audio/*"});
    }

    void showSettings() {
        SharedPreferences prefs = Place.prefs(this);
        View v = getLayoutInflater().inflate(R.layout.form_settings, null);
        TextView text = v.findViewById(R.id.volume_text), language = v.findViewById(R.id.language);
        Slider volume = v.findViewById(R.id.volume);
        volume.setValue(Sounds.volume(this));
        text.setText(getString(R.string.volume, Sounds.volume(this)));
        volume.addOnChangeListener((s, value, user) -> {
            prefs.edit().putInt("volume", Math.round(value)).apply();
            text.setText(getString(R.string.volume, Math.round(value)));
        });
        String[] names = new String[LANGUAGES.length];
        int now = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = i == 0 ? getString(R.string.language_phone) : LANGUAGES[i][1];
            if (LANGUAGES[i][0].equals(prefs.getString("language", ""))) now = i;
        }
        language.setText(names[now]);
        language.setOnClickListener(x -> new MaterialAlertDialogBuilder(this).setTitle(R.string.voice_language)
                .setItems(names, (d, i) -> {
                    prefs.edit().putString("language", LANGUAGES[i][0]).apply();
                    language.setText(names[i]);
                }).show());
        v.findViewById(R.id.about).setOnClickListener(x -> About.show(this));
        new MaterialAlertDialogBuilder(this).setTitle(R.string.settings).setView(v)
                .setPositiveButton(R.string.done, null).show();
    }

    // ---- Small things ----------------------------------------------------------------------------

    private void message(int text) { message(getString(text)); }

    private void message(String text) {
        Snackbar.make(findViewById(R.id.root), text, Snackbar.LENGTH_LONG).setAnchorView(mapWanted ? R.id.panel : R.id.home_bar).show();
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override protected void onStart() {
        super.onStart();
        mapView.onStart();
        TripService.watched = true;
        boolean[] was = {following()};
        Place.prefs(this).registerOnSharedPreferenceChangeListener(changed);
        handler.removeCallbacks(tick);
        tick.run();
        TripService.onChange = () -> {
            if (!mapWanted) home.renderHero(Alarm.all(this), System.currentTimeMillis());
            boolean on = following();
            if (on != was[0]) {
                was[0] = on;
                home.render();
                overview = false;
                render(); // the panel's new height moves the map
                if (on) showJourney();
                else if (map != null) map.moveCamera(under(lat, lng, zoom));
            } else if (on) {
                renderLive();
            }
        };
        Reminders.onFailed = e -> message(R.string.watch_failed);
        if (TripService.active == null) TripService.resume(this);
    }

    @Override protected void onResume() {
        super.onResume();
        mapView.onResume();
        render();
        if (RingService.ringing != null) startActivity(new Intent(this, RingActivity.class));
    }

    @Override protected void onPause() {
        mapView.onPause();
        super.onPause();
    }

    @Override protected void onStop() {
        TripService.watched = false;
        Place.prefs(this).unregisterOnSharedPreferenceChangeListener(changed);
        handler.removeCallbacks(tick);
        TripService.onChange = null;
        Reminders.onFailed = null;
        if (stopLocating != null) stopLocating.run();
        Place.prefs(this).edit().putString("v_lat", String.valueOf(lat)).putString("v_lng", String.valueOf(lng))
                .putFloat("v_zoom", (float) zoom).apply();
        mapView.onStop();
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        mapView.onSaveInstanceState(out);
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        mapView.onLowMemory();
    }

    /** A payment that finished after the app was closed. */
    private void finishPayment() {
        earlier = Support.finishEarlier(this, new Support.Listener() {
            @Override public void onChanged() {}
            @Override public void onEvent(Support.Event e) {
                if (e == Support.Event.THANKS) message(R.string.support_thanks);
            }
        });
    }

    @Override protected void onDestroy() {
        if (earlier != null) earlier.close();
        handler.removeCallbacksAndMessages(null);
        net.shutdownNow();
        mapView.onDestroy();
        super.onDestroy();
    }
}
