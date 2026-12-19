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
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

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
    private TextView status;
    private Run active;
    private Run displayed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        nsd = getSystemService(NsdManager.class);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        layout.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(padding + bars.left, padding + bars.top,
                    padding + bars.right, padding + bars.bottom);
            return insets;
        });

        TextView title = new TextView(this);
        title.setText("AirDrop LAN receiver test");
        title.setTextSize(24);
        layout.addView(title);

        control = new Button(this);
        control.setText("Start receiver test");
        control.setOnClickListener(view -> {
            if (active == null) {
                start();
            } else {
                finish(active, "Stopped after " + active.elapsed() + ".");
            }
        });
        layout.addView(control);

        status = new TextView(this);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText("Ready to advertise and listen for a TCP connection for up to 60 seconds.");
        layout.addView(status);
        setContentView(layout);
    }

    @Override
    protected void onStop() {
        if (active != null) {
            finish(active, "Stopped after " + active.elapsed() + " when the test left the foreground.");
        }
        super.onStop();
    }

    private void start() {
        displayed = null;
        if (nsd == null) {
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

        Run run = new Run(server);
        active = run;
        displayed = run;
        control.setText("Stop receiver test");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText(run.portLabel() + "\nRegistering the local DNS-SD service…");
        main.postDelayed(run.timeout, RUN_LIMIT_MS);

        NsdServiceInfo service = new NsdServiceInfo();
        service.setServiceName(String.format(Locale.ROOT, "%012x", random.nextLong() & 0xffffffffffffL));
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
        close(run.server);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        control.setText("Start receiver test");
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
        final int port;
        final long startedAt = SystemClock.elapsedRealtime();
        final Runnable timeout = () -> finish(this, "No TCP connection in " + elapsed() + ".");
        boolean registrationRequested;
        boolean registrationConfirmed;
        boolean removalRequested;

        Run(ServerSocket server) {
            this.server = server;
            port = server.getLocalPort();
        }

        String portLabel() {
            return "TCP port " + port;
        }

        String registrationLabel() {
            return registrationConfirmed ? "DNS-SD registration confirmed." : "DNS-SD registration unconfirmed.";
        }

        String elapsed() {
            double seconds = (SystemClock.elapsedRealtime() - startedAt) / 1000.0;
            return String.format(Locale.ROOT, "%.1f seconds", seconds);
        }

        void listen() {
            try {
                server.setSoTimeout(RUN_LIMIT_MS);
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
