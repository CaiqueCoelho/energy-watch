package com.caique.energy;

import android.content.Context;
import java.util.function.Consumer;

interface PassiveRegistrar {
    void register(Context context, Consumer<Boolean> registered);
    void unregister(Context context);

    final class Provider {
        static volatile PassiveRegistrar registrar = new HealthServicesRegistrar();
        private Provider() {}
    }
}
