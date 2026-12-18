package dev.airdroid.probe;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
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

import java.util.Collections;

public final class ProbeActivity extends Activity {
    static final String AIRDROP_SERVICE = "_airdrop._tcp";
    private static final int ADVERTISE_PERMISSION_REQUEST = 1;
    private static final int SCAN_PERMISSION_REQUEST = 2;
    private static final int P2P_SCAN_PERMISSION_REQUEST = 3;
    private static final int P2P_CONTROL_PERMISSION_REQUEST = 4;
    private static final int APPLE_COMPANY_ID = 0x004c;
    private static final byte AIRDROP_MESSAGE_TYPE = 0x05;
    private static final byte AIRDROP_MESSAGE_LENGTH = 0x12;
    private static final int ADVERTISE_START_TIMEOUT_MS = 5_000;
    private static final long DISCOVERY_DURATION_MS = 15_000;
    private static final long SCAN_DURATION_MS = 20_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable noServiceFound = () -> finishDiscovery(this.activeAdvertisement == null
            ? R.string.discovery_empty : R.string.bluetooth_discovery_empty);
    private final Runnable advertiseStartTimeout = () -> finishDiscovery(R.string.bluetooth_start_failed);
    private final Runnable noSignalFound = () -> finishSignalScan(getString(R.string.signal_empty));
    private final BroadcastReceiver awareStateChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            showAwareStatus();
        }
    };

    private WifiAwareManager awareManager;
    private NsdManager nsdManager;
    private NsdManager.DiscoveryListener activeDiscovery;
    private BluetoothLeAdvertiser advertiser;
    private AdvertiseCallback activeAdvertisement;
    private BluetoothLeScanner scanner;
    private ScanCallback activeSignalScan;
    private TextView awareStatus;
    private TextView discoveryStatus;
    private TextView signalStatus;
    private Button discover;
    private Button discoverBluetooth;
    private Button scanSignal;
    private Button p2pScan;
    private Button p2pControl;
    private TextView p2pStatus;
    private P2pProbe p2pProbe;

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
        discoverBluetooth = findViewById(R.id.discover_bluetooth);
        discoverBluetooth.setOnClickListener(view -> startBluetoothDiscovery());
        signalStatus = findViewById(R.id.signal_status);
        scanSignal = findViewById(R.id.scan_signal);
        scanSignal.setOnClickListener(view -> startSignalScan());
        p2pStatus = findViewById(R.id.p2p_status);
        p2pScan = findViewById(R.id.p2p_scan);
        p2pControl = findViewById(R.id.p2p_control);
        p2pProbe = new P2pProbe(this, main, p2pStatus::setText, this::setDiscoveryButtonsEnabled);
        p2pScan.setOnClickListener(view -> startP2p(false));
        p2pControl.setOnClickListener(view -> startP2p(true));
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
        if (activeDiscovery != null || activeAdvertisement != null) {
            stopDiscovery();
            discoveryStatus.setText("");
        }
        if (activeSignalScan != null) {
            finishSignalScan("");
        }
        p2pProbe.cancel();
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

    private void startBluetoothDiscovery() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_ADVERTISE}, ADVERTISE_PERMISSION_REQUEST);
            return;
        }

        BluetoothAdapter adapter = bluetoothAdapter();
        advertiser = adapter == null ? null : adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            discoveryStatus.setText(R.string.bluetooth_unavailable);
            return;
        }

        activeAdvertisement = new AdvertiseCallback() {
            @Override
            public void onStartSuccess(AdvertiseSettings settingsInEffect) {
                if (activeAdvertisement == this) {
                    main.removeCallbacks(advertiseStartTimeout);
                    startDiscovery();
                }
            }

            @Override
            public void onStartFailure(int errorCode) {
                if (activeAdvertisement == this) {
                    clearDiscovery();
                    discoveryStatus.setText(getString(R.string.bluetooth_error_code, errorCode));
                }
            }
        };

        // Legacy AirDrop discovery message with empty identity fields, as used by WarpShare.
        byte[] announcement = new byte[20];
        announcement[0] = AIRDROP_MESSAGE_TYPE;
        announcement[1] = AIRDROP_MESSAGE_LENGTH;
        AdvertiseData data = new AdvertiseData.Builder()
                .addManufacturerData(APPLE_COMPANY_ID, announcement)
                .build();
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .setTimeout(ADVERTISE_START_TIMEOUT_MS + (int) DISCOVERY_DURATION_MS)
                .build();

        setDiscoveryButtonsEnabled(false);
        discoveryStatus.setText(R.string.bluetooth_starting);
        try {
            advertiser.startAdvertising(settings, data, activeAdvertisement);
            main.postDelayed(advertiseStartTimeout, ADVERTISE_START_TIMEOUT_MS);
        } catch (IllegalStateException | SecurityException error) {
            finishDiscovery(R.string.bluetooth_start_failed);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == ADVERTISE_PERMISSION_REQUEST) {
            if (granted) {
                startBluetoothDiscovery();
            } else {
                discoveryStatus.setText(R.string.bluetooth_permission_denied);
            }
        } else if (requestCode == SCAN_PERMISSION_REQUEST) {
            if (granted) {
                startSignalScan();
            } else {
                signalStatus.setText(R.string.signal_permission_denied);
            }
        } else if (requestCode == P2P_SCAN_PERMISSION_REQUEST
                || requestCode == P2P_CONTROL_PERMISSION_REQUEST) {
            if (checkSelfPermission(p2pPermission()) == PackageManager.PERMISSION_GRANTED) {
                p2pProbe.start(requestCode == P2P_CONTROL_PERMISSION_REQUEST);
            } else {
                p2pStatus.setText(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        ? R.string.p2p_nearby_denied : R.string.p2p_location_denied);
            }
        }
    }

    private void startP2p(boolean publish) {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            p2pStatus.setText(R.string.p2p_unsupported);
            return;
        }
        if (checkSelfPermission(p2pPermission()) != PackageManager.PERMISSION_GRANTED) {
            String[] permissions = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? new String[] {Manifest.permission.NEARBY_WIFI_DEVICES}
                    : new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
            requestPermissions(permissions, publish ? P2P_CONTROL_PERMISSION_REQUEST : P2P_SCAN_PERMISSION_REQUEST);
            return;
        }
        p2pProbe.start(publish);
    }

    private String p2pPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.NEARBY_WIFI_DEVICES : Manifest.permission.ACCESS_FINE_LOCATION;
    }

    private BluetoothAdapter bluetoothAdapter() {
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        return manager == null ? null : manager.getAdapter();
    }

    private void startSignalScan() {
        String permission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? Manifest.permission.BLUETOOTH_SCAN : Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {permission}, SCAN_PERMISSION_REQUEST);
            return;
        }

        BluetoothAdapter adapter = bluetoothAdapter();
        scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
        if (scanner == null) {
            signalStatus.setText(R.string.signal_unavailable);
            return;
        }

        activeSignalScan = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                if (activeSignalScan == this) {
                    // The system filter matches the header. Do not read or retain the payload.
                    finishSignalScan(getString(R.string.signal_found));
                }
            }

            @Override
            public void onScanFailed(int errorCode) {
                if (activeSignalScan == this) {
                    finishSignalScan(getString(R.string.signal_error_code, errorCode));
                }
            }
        };
        ScanFilter filter = new ScanFilter.Builder()
                .setManufacturerData(APPLE_COMPANY_ID, new byte[] {AIRDROP_MESSAGE_TYPE, AIRDROP_MESSAGE_LENGTH})
                .build();
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        setDiscoveryButtonsEnabled(false);
        signalStatus.setText(R.string.signal_running);
        try {
            scanner.startScan(Collections.singletonList(filter), settings, activeSignalScan);
            main.postDelayed(noSignalFound, SCAN_DURATION_MS);
        } catch (IllegalStateException | SecurityException error) {
            finishSignalScan(getString(R.string.signal_failed));
        }
    }

    private void finishSignalScan(String message) {
        ScanCallback callback = activeSignalScan;
        activeSignalScan = null;
        main.removeCallbacks(noSignalFound);
        try {
            scanner.stopScan(callback);
        } catch (IllegalStateException | SecurityException ignored) {
            // Bluetooth may have been disabled or its permission revoked during the scan.
        }
        scanner = null;
        signalStatus.setText(message);
        setDiscoveryButtonsEnabled(true);
    }

    private void startDiscovery() {
        if (nsdManager == null) {
            finishDiscovery(R.string.discovery_failed);
            return;
        }

        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {}

            @Override
            public void onServiceFound(NsdServiceInfo service) {
                main.post(() -> {
                    if (activeDiscovery == this) {
                        finishDiscovery(activeAdvertisement == null
                                ? R.string.discovery_found : R.string.bluetooth_discovery_found);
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
        setDiscoveryButtonsEnabled(false);
        discoveryStatus.setText(activeAdvertisement == null
                ? R.string.discovery_running : R.string.bluetooth_discovery_running);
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
        if (listener == null) {
            return;
        }
        try {
            nsdManager.stopServiceDiscovery(listener);
        } catch (IllegalArgumentException ignored) {
            // The system can remove the listener before reporting a start failure.
        }
    }

    private void clearDiscovery() {
        activeDiscovery = null;
        main.removeCallbacks(noServiceFound);
        main.removeCallbacks(advertiseStartTimeout);
        AdvertiseCallback advertisement = activeAdvertisement;
        activeAdvertisement = null;
        if (advertisement != null) {
            try {
                advertiser.stopAdvertising(advertisement);
            } catch (IllegalStateException | SecurityException ignored) {
                // Bluetooth may have been disabled or its permission revoked during discovery.
            }
        }
        advertiser = null;
        setDiscoveryButtonsEnabled(true);
    }

    private void setDiscoveryButtonsEnabled(boolean enabled) {
        discover.setEnabled(enabled);
        discoverBluetooth.setEnabled(enabled);
        scanSignal.setEnabled(enabled);
        p2pScan.setEnabled(enabled);
        p2pControl.setEnabled(enabled);
    }
}
