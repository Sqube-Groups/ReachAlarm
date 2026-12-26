package com.sqube.reachalarm;

import android.view.View;
import android.view.ViewGroup;

/**
 * The only place an ad could ever go: below the list of alarms. There are no ads now, so the space stays hidden.
 * To add them later, put the ad view into the slot here and show it. Keep ads off the map and the ringing page.
 */
final class Ads {
    private Ads() {}

    static void attach(ViewGroup slot) {
        slot.setVisibility(View.GONE);
    }
}
