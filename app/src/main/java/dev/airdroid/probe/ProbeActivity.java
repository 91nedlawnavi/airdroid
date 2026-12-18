package dev.airdroid.probe;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.aware.WifiAwareManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.TextView;

public final class ProbeActivity extends Activity {
    private static final String AIRDROP_SERVICE = "_airdrop._tcp";
    private static final long DISCOVERY_DURATION_MS = 15_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable noServiceFound = () -> finishDiscovery(R.string.discovery_empty);
    private final BroadcastReceiver awareStateChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showAwareStatus();
        }
    };

    private WifiAwareManager awareManager;
    private NsdManager nsdManager;
    private NsdManager.DiscoveryListener activeDiscovery;
    private TextView awareStatus;
    private TextView discoveryStatus;
    private Button discover;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_probe);

        awareManager = getSystemService(WifiAwareManager.class);
        nsdManager = getSystemService(NsdManager.class);
        TextView device = findViewById(R.id.device);
        device.setText(getString(R.string.device_info, Build.MODEL, Build.VERSION.RELEASE));
        awareStatus = findViewById(R.id.aware_status);
        discoveryStatus = findViewById(R.id.discovery_status);
        discover = findViewById(R.id.discover);
        discover.setOnClickListener(view -> startDiscovery());
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(WifiAwareManager.ACTION_WIFI_AWARE_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(awareStateChanged, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(awareStateChanged, filter);
        }
        showAwareStatus();
    }

    @Override
    protected void onStop() {
        unregisterReceiver(awareStateChanged);
        if (activeDiscovery != null) {
            stopDiscovery();
            discoveryStatus.setText("");
        }
        super.onStop();
    }

    private void showAwareStatus() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)) {
            awareStatus.setText(R.string.aware_unsupported);
        } else if (awareManager == null || !awareManager.isAvailable()) {
            awareStatus.setText(R.string.aware_unavailable);
        } else {
            awareStatus.setText(R.string.aware_available);
        }
    }

    private void startDiscovery() {
        if (nsdManager == null) {
            discoveryStatus.setText(R.string.discovery_failed);
            return;
        }

        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {}

            @Override
            public void onServiceFound(NsdServiceInfo service) {
                main.post(() -> {
                    if (activeDiscovery == this) {
                        finishDiscovery(R.string.discovery_found);
                    }
                });
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                main.post(() -> {
                    if (activeDiscovery == this) {
                        clearDiscovery();
                        discoveryStatus.setText(getString(R.string.discovery_error_code, errorCode));
                    }
                });
            }

            @Override
            public void onServiceLost(NsdServiceInfo service) {}

            @Override
            public void onDiscoveryStopped(String serviceType) {}

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
        };

        activeDiscovery = listener;
        discover.setEnabled(false);
        discoveryStatus.setText(R.string.discovery_running);
        try {
            nsdManager.discoverServices(AIRDROP_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener);
            main.postDelayed(noServiceFound, DISCOVERY_DURATION_MS);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            clearDiscovery();
            discoveryStatus.setText(R.string.discovery_failed);
        }
    }

    private void finishDiscovery(int message) {
        stopDiscovery();
        discoveryStatus.setText(message);
    }

    private void stopDiscovery() {
        NsdManager.DiscoveryListener listener = activeDiscovery;
        clearDiscovery();
        try {
            nsdManager.stopServiceDiscovery(listener);
        } catch (IllegalArgumentException ignored) {
            // The system can remove the listener before reporting a start failure.
        }
    }

    private void clearDiscovery() {
        activeDiscovery = null;
        main.removeCallbacks(noServiceFound);
        discover.setEnabled(true);
    }
}
