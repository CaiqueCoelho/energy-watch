package com.caique.energy;

import android.content.Context;
import java.util.function.Consumer;

final class FakeRegistrar implements PassiveRegistrar {
    boolean supported = true;
    int registers, unregisters;

    @Override public void register(Context context, Consumer<Boolean> done) {
        registers++;
        done.accept(supported);
    }

    @Override public void unregister(Context context) { unregisters++; }

    static FakeRegistrar install() {
        FakeRegistrar fake = new FakeRegistrar();
        PassiveRegistrar.Provider.registrar = fake;
        return fake;
    }

    static void uninstall() { PassiveRegistrar.Provider.registrar = new HealthServicesRegistrar(); }
}
