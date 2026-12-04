package com.caique.energy;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import androidx.health.services.client.HealthServices;
import androidx.health.services.client.PassiveMonitoringClient;
import androidx.health.services.client.data.DataType;
import androidx.health.services.client.data.PassiveListenerConfig;
import androidx.health.services.client.data.PassiveMonitoringCapabilities;
import androidx.health.services.client.data.UserActivityState;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.Collections;
import java.util.function.Consumer;

final class HealthServicesRegistrar implements PassiveRegistrar {
    @Override public void register(Context context, Consumer<Boolean> registered) {
        try {
            PassiveMonitoringClient client = HealthServices.getClient(context).getPassiveMonitoringClient();
            ListenableFuture<PassiveMonitoringCapabilities> capabilities = client.getCapabilitiesAsync();
            capabilities.addListener(() -> {
                PassiveMonitoringCapabilities supported;
                try { supported = capabilities.get(); }
                catch (Exception unavailable) { registered.accept(false); return; }
                if (!supported.getSupportedDataTypesPassiveMonitoring().contains(DataType.HEART_RATE_BPM)) { registered.accept(false); return; }
                boolean sleep = supported.getSupportedUserActivityStates().contains(UserActivityState.USER_ACTIVITY_ASLEEP)
                    && context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
                PassiveListenerConfig config = new PassiveListenerConfig.Builder()
                    .setDataTypes(Collections.singleton(DataType.HEART_RATE_BPM))
                    .setShouldUserActivityInfoBeRequested(sleep).build();
                ListenableFuture<Void> set = client.setPassiveListenerServiceAsync(HeartListener.class, config);
                set.addListener(() -> {
                    try { set.get(); registered.accept(true); }
                    catch (Exception failed) { registered.accept(false); }
                }, context.getMainExecutor());
            }, context.getMainExecutor());
        } catch (RuntimeException unavailable) {
            registered.accept(false);
        }
    }

    @Override public void unregister(Context context) {
        try { HealthServices.getClient(context).getPassiveMonitoringClient().clearPassiveListenerServiceAsync(); }
        catch (RuntimeException ignored) {}
    }
}
