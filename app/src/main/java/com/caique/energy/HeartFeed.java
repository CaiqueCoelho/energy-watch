package com.caique.energy;

import android.content.Context;

interface HeartFeed {
    void start();
    void flush();
    void stop();

    interface Factory { HeartFeed create(Context context); }

    final class Provider {
        static volatile Factory factory = SensorHeartFeed::new;
        private Provider() {}
    }
}
