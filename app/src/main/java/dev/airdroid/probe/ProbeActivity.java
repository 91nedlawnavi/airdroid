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
import android.bluetooth.le.ScanRecord;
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
import android.os.SystemClock;
import android.widget.Button;
import android.widget.TextView;

import java.security.SecureRandom;
import java.util.Collections;

public final class ProbeActivity extends Activity {
    static final String AIRDROP_SERVICE = "_airdrop._tcp";
    private static final int BASELINE_PERMISSION_REQUEST = 1;
    private static final int SCAN_PERMISSION_REQUEST = 2;
    private static final int P2P_SCAN_PERMISSION_REQUEST = 3;
    private static final int P2P_CONTROL_PERMISSION_REQUEST = 4;
    private static final int ANONYMOUS_V3_PERMISSION_REQUEST = 5;
    private static final int PICKER_PERMISSION_REQUEST = 6;
    private static final int PICKER_SECONDS = 90;
    private static final int ADVERTISE_START_TIMEOUT_MS = 5_000;
    private static final long DISCOVERY_DURATION_MS = 15_000;
    private static final long SCAN_DURATION_MS = 20_000;

    private enum WakeMode {
        BASELINE(R.string.discover_bluetooth_baseline_button, BASELINE_PERMISSION_REQUEST),
        ANONYMOUS_V3(R.string.discover_bluetooth_v3_button, ANONYMOUS_V3_PERMISSION_REQUEST);

        final int label;
        final int permissionRequest;

        WakeMode(int label, int permissionRequest) {
            this.label = label;
            this.permissionRequest = permissionRequest;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();
    private final Runnable noServiceFound = () -> finishLanDiscovery(R.string.discovery_empty);
    private final Runnable advertiseStartTimeout = () -> failBluetoothStart(R.string.bluetooth_start_timeout);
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
    private WakeMode activeWakeMode;
    private BluetoothLeScanner scanner;
    private ScanCallback activeSignalScan;
    private TextView awareStatus;
    private TextView discoveryStatus;
    private TextView signalStatus;
    private Button discover;
    private Button discoverBluetoothBaseline;
    private Button discoverBluetoothV3;
    private Button scanSignal;
    private Button comparePicker;
    private TextView pickerStatus;
    private HotspotQuestions questions;
    private long listeningSince;
    private final Runnable pickerTick = this::showPickerProgress;
    private final Runnable pickerStartTimeout = () -> finishPicker(R.string.picker_failed);
    private Button p2pScan;
    private Button p2pControl;
    private TextView p2pStatus;
    private P2pProbe p2pProbe;
    private boolean started;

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
        discoverBluetoothBaseline = findViewById(R.id.discover_bluetooth_baseline);
        discoverBluetoothBaseline.setOnClickListener(view -> startBluetoothDiscovery(WakeMode.BASELINE));
        discoverBluetoothV3 = findViewById(R.id.discover_bluetooth_v3);
        discoverBluetoothV3.setOnClickListener(view -> startBluetoothDiscovery(WakeMode.ANONYMOUS_V3));
        signalStatus = findViewById(R.id.signal_status);
        scanSignal = findViewById(R.id.scan_signal);
        scanSignal.setOnClickListener(view -> startSignalScan(false));
        comparePicker = findViewById(R.id.compare_picker);
        pickerStatus = findViewById(R.id.picker_status);
        comparePicker.setOnClickListener(view -> {
            if (questions == null) startSignalScan(true);
            else finishPicker(R.string.picker_stopped);
        });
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
        started = true;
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
        started = false;
        unregisterReceiver(awareStateChanged);
        if (activeDiscovery != null || activeAdvertisement != null) {
            showDiscoveryStatus(activeWakeMode, getString(R.string.discovery_cancelled));
            stopDiscovery();
        }
        if (questions != null) {
            finishPicker(R.string.picker_stopped);
        } else if (activeSignalScan != null) {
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

    private void startBluetoothDiscovery(WakeMode mode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.BLUETOOTH_ADVERTISE}, mode.permissionRequest);
            return;
        }

        BluetoothAdapter adapter = bluetoothAdapter();
        advertiser = adapter == null ? null : adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) {
            showDiscoveryStatus(mode, getString(R.string.bluetooth_unavailable));
            return;
        }

        activeWakeMode = mode;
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
                    failBluetoothStart(R.string.bluetooth_error_code, errorCode);
                }
            }
        };

        AdvertiseData data = new AdvertiseData.Builder()
                .addManufacturerData(AirDropSignal.APPLE_COMPANY_ID, announcementFor(mode))
                .build();
        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .setTimeout(ADVERTISE_START_TIMEOUT_MS + (int) DISCOVERY_DURATION_MS)
                .build();

        setDiscoveryButtonsEnabled(false);
        showDiscoveryStatus(mode, getString(R.string.bluetooth_starting));
        try {
            main.postDelayed(advertiseStartTimeout, ADVERTISE_START_TIMEOUT_MS);
            advertiser.startAdvertising(settings, data, activeAdvertisement);
        } catch (IllegalStateException | SecurityException error) {
            failBluetoothStart(R.string.bluetooth_start_failed);
        }
    }

    private byte[] announcementFor(WakeMode mode) {
        if (mode == WakeMode.BASELINE) {
            return AirDropSignal.baseline();
        }
        byte[] tag = new byte[AirDropSignal.TAG_LENGTH];
        random.nextBytes(tag);
        return AirDropSignal.anonymousV3(tag);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (!started) {
            return;
        }
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == BASELINE_PERMISSION_REQUEST || requestCode == ANONYMOUS_V3_PERMISSION_REQUEST) {
            WakeMode mode = requestCode == BASELINE_PERMISSION_REQUEST ? WakeMode.BASELINE : WakeMode.ANONYMOUS_V3;
            if (granted) {
                startBluetoothDiscovery(mode);
            } else {
                showDiscoveryStatus(mode, getString(R.string.bluetooth_permission_denied));
            }
        } else if (requestCode == SCAN_PERMISSION_REQUEST || requestCode == PICKER_PERMISSION_REQUEST) {
            if (granted) {
                startSignalScan(requestCode == PICKER_PERMISSION_REQUEST);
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

    private void startSignalScan(boolean compare) {
        String permission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ? Manifest.permission.BLUETOOTH_SCAN : Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {permission},
                    compare ? PICKER_PERMISSION_REQUEST : SCAN_PERMISSION_REQUEST);
            return;
        }
        if (compare) startPicker();
        else listenForBluetooth();
    }

    private void listenForBluetooth() {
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
                    ScanRecord record = result.getScanRecord();
                    int version = AirDropSignal.readVersion(record == null ? null
                            : record.getManufacturerSpecificData(AirDropSignal.APPLE_COMPANY_ID));
                    finishSignalScan(version == AirDropSignal.VERSION_UNAVAILABLE
                            ? getString(R.string.signal_found)
                            : getString(R.string.signal_version_found, version));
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
                .setManufacturerData(AirDropSignal.APPLE_COMPANY_ID, AirDropSignal.header())
                .build();
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build();

        setDiscoveryButtonsEnabled(false);
        signalStatus.setText(R.string.signal_running);
        try {
            scanner.startScan(Collections.singletonList(filter), settings, activeSignalScan);
            if (questions == null) main.postDelayed(noSignalFound, SCAN_DURATION_MS);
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
        if (questions == null) setDiscoveryButtonsEnabled(true);
    }

    private void startPicker() {
        HotspotQuestions run = new HotspotQuestions();
        questions = run;
        listeningSince = 0;
        setDiscoveryButtonsEnabled(false);
        comparePicker.setText(R.string.picker_stop);
        comparePicker.setKeepScreenOn(true);
        signalStatus.setText("");
        pickerStatus.setText(R.string.picker_starting);
        main.postDelayed(pickerStartTimeout, 5000);
        new Thread(() -> run.listen(
                () -> main.post(() -> {
                    if (questions != run) return;
                    main.removeCallbacks(pickerStartTimeout);
                    listeningSince = SystemClock.elapsedRealtime();
                    listenForBluetooth();
                    showPickerProgress();
                }),
                () -> main.post(() -> {
                    if (questions == run) finishPicker(R.string.picker_failed);
                })), "hotspot-questions").start();
    }

    private int elapsedSeconds() {
        return (int) ((SystemClock.elapsedRealtime() - listeningSince) / 1000);
    }

    private void showPickerProgress() {
        if (elapsedSeconds() >= PICKER_SECONDS) {
            finishPicker(R.string.picker_complete);
            return;
        }
        showCounts(R.string.picker_running);
        main.postDelayed(pickerTick, 1000);
    }

    private void showCounts(int state) {
        pickerStatus.setText(getString(R.string.picker_counts, getString(state), elapsedSeconds(),
                familyCounts(questions.joinedV4, questions.ipv4),
                familyCounts(questions.joinedV6, questions.ipv6)));
    }

    private String familyCounts(boolean joined, HotspotQuestions.Counts counts) {
        return joined ? getString(R.string.picker_family, counts.browse, counts.resolve, counts.control)
                : getString(R.string.picker_unavailable);
    }

    private void finishPicker(int state) {
        main.removeCallbacks(pickerStartTimeout);
        main.removeCallbacks(pickerTick);
        questions.close();
        if (activeSignalScan != null) {
            finishSignalScan(getString(state == R.string.picker_complete
                    ? R.string.signal_empty : R.string.signal_stopped));
        }
        if (listeningSince == 0) pickerStatus.setText(state);
        else showCounts(state);
        questions = null;
        comparePicker.setKeepScreenOn(false);
        comparePicker.setText(R.string.picker_button);
        setDiscoveryButtonsEnabled(true);
    }

    private void startDiscovery() {
        if (nsdManager == null) {
            finishLanDiscovery(R.string.discovery_failed);
            return;
        }

        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {}

            @Override
            public void onServiceFound(NsdServiceInfo service) {
                main.post(() -> {
                    if (activeDiscovery == this) {
                        finishLanDiscovery(R.string.discovery_found);
                    }
                });
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                main.post(() -> {
                    if (activeDiscovery == this) {
                        showLanStatus(R.string.discovery_error_code, errorCode);
                        clearDiscovery();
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
        showLanStatus(R.string.discovery_running);
        try {
            nsdManager.discoverServices(AIRDROP_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener);
            main.postDelayed(noServiceFound, DISCOVERY_DURATION_MS);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            showLanStatus(R.string.discovery_failed);
            clearDiscovery();
        }
    }

    private void failBluetoothStart(int message, Object... args) {
        showDiscoveryStatus(activeWakeMode, getString(message, args));
        stopDiscovery();
    }

    private void finishLanDiscovery(int message) {
        showLanStatus(message);
        stopDiscovery();
    }

    private void showLanStatus(int message, Object... args) {
        String status = getString(message, args);
        if (activeWakeMode != null) {
            status = getString(R.string.bluetooth_discovery_status, status);
        }
        showDiscoveryStatus(activeWakeMode, status);
    }

    private void showDiscoveryStatus(WakeMode mode, String status) {
        discoveryStatus.setText(mode == null ? status
                : getString(R.string.discovery_mode_status, getString(mode.label), status));
    }

    private void stopDiscovery() {
        NsdManager.DiscoveryListener listener = activeDiscovery;
        clearDiscovery();
        if (listener == null) {
            return;
        }
        try {
            nsdManager.stopServiceDiscovery(listener);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ignored) {
            // The listener or the network service may already be gone.
        }
    }

    private void clearDiscovery() {
        activeDiscovery = null;
        main.removeCallbacks(noServiceFound);
        main.removeCallbacks(advertiseStartTimeout);
        AdvertiseCallback advertisement = activeAdvertisement;
        activeAdvertisement = null;
        activeWakeMode = null;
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
        discoverBluetoothBaseline.setEnabled(enabled);
        discoverBluetoothV3.setEnabled(enabled);
        scanSignal.setEnabled(enabled);
        comparePicker.setEnabled(enabled || questions != null);
        p2pScan.setEnabled(enabled);
        p2pControl.setEnabled(enabled);
    }
}
