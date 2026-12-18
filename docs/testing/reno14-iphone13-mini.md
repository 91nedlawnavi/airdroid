# Reno14 5G and iPhone 13 mini test log

Tested December 18, 2026 with airdroid probes v0.1 through v0.3. [Commit `020f82f`](https://github.com/91nedlawnavi/airdroid/commit/020f82f63e662523404d13701b39669cfc7ce48f) contains the v0.3 source.

- **Android:** Stock OPPO Reno14 5G, model CPH2737, Android 16 (API 36), ColorOS 16.1.0.
- **Apple:** iPhone 13 mini. The iOS version was not recorded. Receiving was set to **Everyone for 10 Minutes**. The iPhone was idle for the Bluetooth control scan and showed its AirDrop recipient picker for the comparison.
- **Network:** Both phones were on the same Wi-Fi for the LAN tests. The first LAN scan ran with Bluetooth off on the Reno and was repeated with Bluetooth enabled. The probe used Android’s public APIs.

## Results

| Check | Outcome | What it establishes |
| --- | --- | --- |
| v0.3 build and install | **Pass** | The debug APK built, its signature verified, and v0.3 ran on the Reno14. Lint completed with zero errors and five warnings. |
| Receive a legacy AirDrop Bluetooth signal | **Pass** | No match while the iPhone was idle. The Reno detected a matching announcement with the iPhone’s AirDrop picker open. The scanner does not identify the advertiser. |
| Start a legacy AirDrop Bluetooth advertisement | **Pass on Android** | Android reported successful startup. Receipt or a response on the iPhone was not verified. |
| Discover an AirDrop service on shared Wi-Fi | **Failed to discover** | No service appeared in the plain scan or the Bluetooth-assisted scan. These tests only checked the LAN. |
| Appear in the iPhone’s AirDrop picker | **No recipient seen** | The iPhone showed **No People Found**. The probe did not implement a recipient. |
| Read Android Wi-Fi capabilities | **Wi-Fi Direct present; Wi-Fi Aware absent** | The Reno advertises Wi-Fi Direct but does not advertise `android.hardware.wifi.aware` to apps. |
| Establish direct Wi-Fi and transfer a file | **Not tested** | No direct link or file transfer was attempted. |

## Recorded output

The excerpts below are from the terminal, probe screen, and iPhone picker. The labels identify the test conditions.

### Wi-Fi capabilities and LAN discovery

`adb shell pm has-feature android.hardware.wifi.aware` returned `false`. The feature list included `feature:android.hardware.wifi.direct`.

```text
device: CPH2737 · Android 16
aware_status: This Android build does not advertise Wi-Fi Aware.
discovery_status: No AirDrop service appeared on the local network. This does not determine whether a direct connection is possible.
```

The repeat with both radios enabled produced the same result. The v0.2 Bluetooth-assisted run then reported:

```text
Startup: Bluetooth advertising started. Looking for a local AirDrop service…
Result: Bluetooth advertising started. No AirDrop service appeared on the local network.
```

### Bluetooth listening

The v0.3 scans used the same Reno14 and iPhone 13 mini. The first ran while the picker was closed. The second ran after opening **Share → AirDrop** on the iPhone.

```text
iPhone idle: No legacy AirDrop Bluetooth signal appeared during the scan.
iPhone AirDrop picker open: Received a legacy AirDrop Bluetooth signal.
```

The iPhone's picker showed `No People Found`. The Reno’s Bluetooth setting was restored after the scans.

### Build and setup

```text
BUILD SUCCESSFUL in 27s
0 errors, 5 warnings
```

Lint warned that some attributes are ignored on older Android versions and that the probe uses the default icon. The APK signature check succeeded.

| Setup failure | Recovery |
| --- | --- |
| The first ADB bridge attempt returned `Connection reset by peer`. The laptop had no ADB server listening on port 5037. | Starting the laptop’s ADB server made the Reno visible to the cloud ADB client. Local testers can use ADB directly over USB. |
| The first streamed APK install timed out. A later install also timed out after the package had updated. | Push the APK and run `pm install` on the phone if streaming stalls. Check the installed version before retrying a timed-out install. |
| A Bluetooth-assisted run started advertising after the permission prompt but hit the test harness deadline before it recorded a final result. | Repeating the full run with Nearby devices permission already granted produced the LAN result above. |

## Reproduce or extend the test

Follow the [build and device steps](../../README.md#build-and-install) and the [probe instructions](../../README.md#try-the-probe-on-a-reno14). Test idle listening and picker-open listening separately, and report the two LAN scans separately. Include the iOS version in new reports so results can be compared across releases.

Useful follow-ups are reproducing the Bluetooth result on another stock Android phone, checking whether the Bluetooth-assisted LAN result differs across iOS versions, and using a working Apple-to-Apple AirDrop exchange as a control when investigating direct Wi-Fi. See [Contributing](../../CONTRIBUTING.md) for the report format.

Probe v0.4 adds a separate [direct Wi-Fi experiment and hardware log](direct-wifi.md).
