package dev.airdroid.probe;

import android.content.Context;
import android.net.wifi.p2p.WifiP2pManager;
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo;
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest;
import android.os.Build;
import android.os.Handler;

import java.util.Collections;
import java.util.function.Consumer;

final class P2pProbe {
    private static final String CONTROL_INSTANCE = "airdroid-ad2-control";
    private static final String AIRDROP_REGISTRATION_TYPE = ProbeActivity.AIRDROP_SERVICE + ".local.";
    private static final long START_TIMEOUT_MS = 5_000;
    private static final long SCAN_DURATION_MS = 25_000;
    private static final long CONTROL_DURATION_MS = 60_000;

    private final Context context;
    private final WifiP2pManager manager;
    private final Handler main;
    private final Consumer<String> showStatus;
    private final Consumer<Boolean> setButtonsEnabled;
    private Run active;

    P2pProbe(Context context, Handler main, Consumer<String> showStatus,
            Consumer<Boolean> setButtonsEnabled) {
        this.context = context;
        this.manager = context.getSystemService(WifiP2pManager.class);
        this.main = main;
        this.showStatus = showStatus;
        this.setButtonsEnabled = setButtonsEnabled;
    }

    void start(boolean publish) {
        if (active != null) {
            return;
        }
        if (manager == null) {
            showStatus.accept(context.getString(R.string.p2p_unsupported));
            return;
        }
        active = new Run();
        setButtonsEnabled.accept(false);
        active.start(publish);
    }

    void cancel() {
        if (active != null) {
            active.finish(R.string.p2p_cancelled);
        }
    }

    private final class Run {
        private WifiP2pManager.Channel channel;
        private boolean scanning;
        private boolean publishing;
        private boolean listening;
        private int timeoutResult;
        private final Runnable timeout = () -> finish(timeoutResult);

        void start(boolean publish) {
            showStatus.accept(context.getString(R.string.p2p_starting));
            waitFor(START_TIMEOUT_MS, R.string.p2p_start_timeout);
            try {
                channel = manager.initialize(context, main.getLooper(),
                        () -> finish(R.string.p2p_disconnected));
                if (channel == null) {
                    finish(R.string.p2p_unavailable);
                    return;
                }
                if (publish) {
                    publishing = true;
                    WifiP2pDnsSdServiceInfo control = WifiP2pDnsSdServiceInfo.newInstance(
                            CONTROL_INSTANCE, ProbeActivity.AIRDROP_SERVICE, Collections.emptyMap());
                    manager.addLocalService(channel, control,
                            onAction(R.string.p2p_publish_step, this::startControlListening));
                } else {
                    requestDiscovery();
                }
            } catch (IllegalStateException | SecurityException error) {
                finish(R.string.p2p_unavailable);
            }
        }

        private void startControlListening() {
            listening = true;
            waitFor(START_TIMEOUT_MS, R.string.p2p_start_timeout);
            WifiP2pManager.ActionListener listener = onAction(R.string.p2p_listen_step, () -> {
                showStatus.accept(context.getString(R.string.p2p_control_running));
                waitFor(CONTROL_DURATION_MS, R.string.p2p_control_done);
            });
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.startListening(channel, listener);
                } else {
                    manager.discoverPeers(channel, listener);
                }
            } catch (IllegalStateException | SecurityException error) {
                finish(R.string.p2p_unavailable);
            }
        }

        private void requestDiscovery() {
            manager.setDnsSdResponseListeners(channel, (instance, type, device) -> {
                if (scanning && AIRDROP_REGISTRATION_TYPE.equalsIgnoreCase(type)) {
                    finish(CONTROL_INSTANCE.equalsIgnoreCase(instance)
                            ? R.string.p2p_control_found : R.string.p2p_match_found);
                }
            }, null);
            manager.addServiceRequest(channel,
                    WifiP2pDnsSdServiceRequest.newInstance(ProbeActivity.AIRDROP_SERVICE),
                    onAction(R.string.p2p_query_step, this::startDiscovery));
        }

        private void startDiscovery() {
            scanning = true;
            waitFor(START_TIMEOUT_MS, R.string.p2p_start_timeout);
            try {
                manager.discoverServices(channel, onAction(R.string.p2p_scan_step, () -> {
                    showStatus.accept(context.getString(R.string.p2p_scan_running));
                    waitFor(SCAN_DURATION_MS, R.string.p2p_scan_empty);
                }));
            } catch (IllegalStateException | SecurityException error) {
                finish(R.string.p2p_unavailable);
            }
        }

        private WifiP2pManager.ActionListener onAction(int step, Runnable onSuccess) {
            return new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    if (active == Run.this) {
                        onSuccess.run();
                    }
                }

                @Override
                public void onFailure(int reason) {
                    finish(R.string.p2p_action_failed, context.getString(step), reason);
                }
            };
        }

        private void waitFor(long duration, int result) {
            main.removeCallbacks(timeout);
            timeoutResult = result;
            main.postDelayed(timeout, duration);
        }

        private void finish(int status, Object... args) {
            if (active != this) {
                return;
            }
            active = null;
            main.removeCallbacks(timeout);
            if (channel != null) {
                try {
                    try {
                        if (listening && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            manager.stopListening(channel, null);
                        } else if (scanning || listening) {
                            manager.stopPeerDiscovery(channel, null);
                        }
                    } finally {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            // Closing the channel also releases its services and requests.
                            channel.close();
                        } else if (publishing) {
                            manager.clearLocalServices(channel, null);
                        } else {
                            manager.setDnsSdResponseListeners(channel, null, null);
                            manager.clearServiceRequests(channel, null);
                        }
                    }
                } catch (IllegalStateException | SecurityException ignored) {
                    // The P2P service may have disconnected or access may have been revoked.
                }
            }
            showStatus.accept(context.getString(status, args));
            setButtonsEnabled.accept(true);
        }
    }
}
