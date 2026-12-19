package dev.airdroid.probe.reverse;

import android.app.Activity;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import dev.airdroid.probe.StagedReceiver;

import java.io.Closeable;
import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.SecureRandom;
import java.util.Locale;

public final class ReceiverActivity extends Activity {
    private static final int PREFERRED_PORT = 8770;
    private static final int RUN_LIMIT_MS = 60_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();

    private NsdManager nsd;
    private Button control;
    private Button staged;
    private Spinner mode;
    private CheckBox longTtl;
    private CheckBox extendedFlags;
    private TextView status;
    private Run active;
    private Run displayed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        nsd = getSystemService(NsdManager.class);

        ScrollView scroll = new ScrollView(this);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding, padding, padding);
        scroll.addView(layout);

        TextView title = new TextView(this);
        title.setText("AirDrop LAN receiver test");
        title.setTextSize(24);
        layout.addView(title);

        control = new Button(this);
        control.setText("Start receiver test");
        control.setOnClickListener(view -> {
            if (active == null) {
                start(false);
            } else {
                finish(active, "Stopped after " + active.elapsed() + ".");
            }
        });
        layout.addView(control);

        staged = new Button(this);
        staged.setText("Answer picker in stages");
        staged.setOnClickListener(view -> start(true));
        layout.addView(staged);

        mode = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item);
        for (StagedReceiver.Mode option : StagedReceiver.Mode.values()) {
            choices.add(switch (option) {
                case SEPARATE -> "TXT and SRV separately";
                case TOGETHER -> "TXT + SRV together";
                case BUNDLE -> "TXT + SRV with addresses";
                case COMPLETE -> "Full details with browse (RFC 6763)";
            });
        }
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        mode.setAdapter(choices);
        mode.setMinimumHeight(padding * 2);
        layout.addView(mode);
        longTtl = new CheckBox(this);
        longTtl.setText("Use 30 s TXT lifetime (default 10 s)");
        layout.addView(longTtl);
        extendedFlags = new CheckBox(this);
        extendedFlags.setText("Use flags=1019 (default 137)");
        layout.addView(extendedFlags);

        status = new TextView(this);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText("Use the standard Android service or reply in stages on the Reno hotspot. "
                + "The listener closes the first TCP connection without reading data.");
        layout.addView(status);
        setContentView(scroll);
    }

    @Override
    protected void onStop() {
        if (active != null) {
            finish(active, "Stopped after " + active.elapsed() + " when the test left the foreground.");
        }
        super.onStop();
    }

    private void start(boolean inStages) {
        displayed = null;
        if (!inStages && nsd == null) {
            status.setText("Android network service discovery is unavailable.");
            return;
        }

        ServerSocket server;
        try {
            server = openServer();
        } catch (IOException | SecurityException error) {
            status.setText("Could not open a TCP listening socket.");
            return;
        }

        String id = String.format(Locale.ROOT, "%012x", random.nextLong() & 0xffffffffffffL);
        Run run = new Run(server, inStages
                ? new StagedReceiver(id, server.getLocalPort(),
                        StagedReceiver.Mode.values()[mode.getSelectedItemPosition()],
                        longTtl.isChecked() ? 30 : 10, extendedFlags.isChecked() ? 1019 : 137)
                : null);
        active = run;
        displayed = run;
        control.setText("Stop receiver test");
        setStagedControlsEnabled(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        main.postDelayed(run.timeout, run.limitMs());
        if (inStages) {
            status.setText(run.portLabel() + "\nJoining mDNS groups on ap0…");
            run.responder.start(() -> main.post(run.refresh),
                    () -> main.post(() -> finish(run, "Could not listen on the hotspot.")));
            new Thread(run::listen, "receiver-test-accept").start();
            return;
        }

        status.setText(run.portLabel() + "\nRegistering the local DNS-SD service…");
        NsdServiceInfo service = new NsdServiceInfo();
        service.setServiceName(id);
        service.setServiceType("_airdrop._tcp");
        service.setPort(run.port);
        service.setAttribute("flags", "137");
        try {
            nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, main::post, run);
            run.registrationRequested = true;
        } catch (IllegalArgumentException | IllegalStateException | SecurityException error) {
            finish(run, "Android could not request DNS-SD registration.");
            return;
        }

        new Thread(run::listen, "receiver-test-accept").start();
    }

    private void setStagedControlsEnabled(boolean enabled) {
        staged.setEnabled(enabled);
        mode.setEnabled(enabled);
        longTtl.setEnabled(enabled);
        extendedFlags.setEnabled(enabled);
    }

    private static ServerSocket openServer() throws IOException {
        try {
            return new ServerSocket(PREFERRED_PORT, 1);
        } catch (BindException busy) {
            return new ServerSocket(0, 1);
        }
    }

    private void finish(Run run, String outcome) {
        if (active != run) {
            return;
        }
        active = null;
        main.removeCallbacks(run.timeout);
        main.removeCallbacks(run.refresh);
        if (run.responder != null) run.responder.close();
        close(run.server);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        control.setText("Start receiver test");
        setStagedControlsEnabled(true);
        status.setText(run.portLabel() + "\n" + run.registrationLabel() + "\n" + outcome);
        run.unregister();
    }

    private static void close(Closeable socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Cleanup is best-effort if Android has already closed the socket.
        }
    }

    private final class Run implements NsdManager.RegistrationListener {
        final ServerSocket server;
        final StagedReceiver responder;
        final int port;
        final long startedAt = SystemClock.elapsedRealtime();
        final Runnable timeout = () -> finish(this, "No TCP connection in " + elapsed() + ".");
        final Runnable refresh = this::showStaged;
        boolean registrationRequested;
        boolean registrationConfirmed;
        boolean removalRequested;

        Run(ServerSocket server, StagedReceiver responder) {
            this.server = server;
            this.responder = responder;
            port = server.getLocalPort();
        }

        int limitMs() {
            return responder == null ? RUN_LIMIT_MS : 90_000;
        }

        void showStaged() {
            if (active != this) return;
            status.setText(portLabel() + " · " + elapsed() + "\n" + registrationLabel());
            main.postDelayed(refresh, 1000);
        }

        String portLabel() {
            return "TCP port " + port;
        }

        String registrationLabel() {
            if (responder != null) return responder.status();
            return registrationConfirmed ? "DNS-SD registration confirmed." : "DNS-SD registration unconfirmed.";
        }

        String elapsed() {
            double seconds = (SystemClock.elapsedRealtime() - startedAt) / 1000.0;
            return String.format(Locale.ROOT, "%.1f seconds", seconds);
        }

        void listen() {
            try {
                server.setSoTimeout(limitMs());
                Socket client = server.accept();
                String foundAt = elapsed();
                close(client);
                main.post(() -> finish(this, "Accepted a TCP connection after " + foundAt + "."));
            } catch (SocketTimeoutException error) {
                main.post(timeout);
            } catch (IOException | SecurityException error) {
                main.post(() -> finish(this, "TCP listener stopped with an error after " + elapsed() + "."));
            }
        }

        void unregister() {
            if (!registrationRequested || removalRequested) {
                return;
            }
            try {
                nsd.unregisterService(this);
                removalRequested = true;
            } catch (IllegalArgumentException ignored) {
                // Android can remove the listener when registration has already failed.
            } catch (IllegalStateException | SecurityException error) {
                showRemovalProblem("Android could not request DNS-SD removal.");
            }
        }

        @Override
        public void onServiceRegistered(NsdServiceInfo service) {
            registrationConfirmed = true;
            if (active == this) {
                status.setText(portLabel() + "\n" + registrationLabel() + "\nListening for TCP…");
            } else {
                unregister();
            }
        }

        @Override
        public void onRegistrationFailed(NsdServiceInfo service, int error) {
            registrationRequested = false;
            finish(this, "DNS-SD registration failed (Android code " + error + ").");
        }

        @Override
        public void onServiceUnregistered(NsdServiceInfo service) {}

        @Override
        public void onUnregistrationFailed(NsdServiceInfo service, int error) {
            if (error != NsdManager.FAILURE_OPERATION_NOT_RUNNING) {
                showRemovalProblem("Android could not confirm DNS-SD removal (code " + error + ").");
            }
        }

        private void showRemovalProblem(String message) {
            if (displayed == this) {
                status.append("\n" + message);
            }
        }
    }
}
