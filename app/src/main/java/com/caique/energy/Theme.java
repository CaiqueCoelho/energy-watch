package com.caique.energy;

import android.graphics.Color;

final class Theme {
    static final int BACKGROUND = Color.rgb(10, 18, 28);
    static final int CARD = Color.rgb(26, 38, 52);
    static final int TRACK = Color.rgb(38, 50, 62);
    static final int TEXT = Color.WHITE;
    static final int MUTED = Color.rgb(159, 179, 200);
    static final int PRIMARY = Color.rgb(76, 130, 255);
    static final int DANGER = Color.rgb(120, 36, 40);
    static final int OK = Color.rgb(129, 199, 132);
    static final int WARN = Color.rgb(255, 183, 77);

    private Theme() {}

    static int band(Rules.ScoreBand band) {
        switch (band) {
            case HIGH: return Color.rgb(102, 214, 140);
            case MID: return Color.rgb(255, 193, 77);
            case LOW: return Color.rgb(255, 110, 110);
            default: return Color.rgb(120, 140, 160);
        }
    }
}
