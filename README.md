# airdroid

airdroid is an Android project for sharing files directly with the built-in AirDrop on iPhone. The target is a regular Android app that works across vendors, starting with the OPPO Reno14 5G on stock ColorOS. A successful transfer uses the usual AirDrop recipient picker and acceptance prompt on iPhone and works without an iPhone app, a shared router, or vendor-specific Quick Share support.

The current probe is v0.6. The iPhone 13 mini’s AirDrop picker triggered Bluetooth v3 announcements and IPv4 and IPv6 searches on the Reno14 hotspot. In the separate **LAN receiver 0.5** experiment, tripling the TXT cache lifetime moved repeated questions from about 8 to 23 seconds. This suggests that the answers reached a client. Sending the host and port in the first browse reply produced hostname queries without a separate SRV lookup. The picker still showed no recipient, while Safari reached the same listener in a separate run. [Measurements and possible AWDL workaround](docs/testing/picker-questions.md#txt-refresh-and-first-browse-replies)

## Verified on hardware

The v0.3 results below are from a stock OPPO Reno14 5G (CPH2737, Android 16, ColorOS 16.1.0) and an iPhone 13 mini. See the [v0.4 hardware results](docs/testing/direct-wifi.md#real-hardware) for the separate Wi-Fi Direct scans.

| Test | Result |
| --- | --- |
| Listen for AirDrop with the iPhone idle, then with its AirDrop picker open | No matching signal while idle. The Reno14 detected a legacy AirDrop announcement with the picker open. |
| Send a legacy AirDrop announcement from the Reno14 | Android reported that Bluetooth advertising started. The experiment did not verify receipt on the iPhone. |
| Look for an AirDrop service on shared Wi-Fi | No service on either the plain scan or the scan that followed the Bluetooth advertisement. |
| Check Wi-Fi features exposed by ColorOS | Wi-Fi Direct was advertised. Wi-Fi Aware was absent from Android’s reported features. |

The iPhone still showed **No People Found**. The probe observes discovery signals and has yet to establish a connection or register the Reno14 as a recipient.

The [hardware test log](docs/testing/reno14-iphone13-mini.md) includes the recorded output, setup failures, and checks still to run. See [Contributing](CONTRIBUTING.md) for test instructions and a [device report template](https://github.com/91nedlawnavi/airdroid/issues/new?template=device-test.md).

In the [v0.5 hotspot tests](docs/testing/bluetooth-comparison.md#reno14-and-iphone-13-mini-test-log), all three discovery modes detected a laptop’s test service. In the reverse direction, the Reno14 received a direct TCP connection during an iPhone Safari request. The native AirDrop picker made no observed connection to the same listener in 60 seconds. See the [receiver experiment and ESP32-C5 compatibility checks](experiments/README.md) for reproduction steps and open-source references.

The [v0.6 receiver tests](docs/testing/picker-questions.md#staged-receiver-results) separated a search for nearby services from a request for metadata (TXT) and a request for the endpoint (SRV). The iPhone Safari control resolved a new local hostname and reached port 8770. The picker reached the metadata step with both **Receiving Off** and **Everyone for 10 Minutes**. A normal AirDrop prompt and file transfer remain unverified.

## What we know

- The Reno14 5G's documented **Share to iPhone** flow uses O+ Connect on iOS. Google’s separate Quick Share integration works both ways with stock AirDrop. It launched on Pixel 10 and expanded to other phones. Google’s device list includes some OPPO Find models and does not list the Reno14 5G. [OPPO Reno14 documentation](https://www.oppo.com/ae/smartphones/series-reno/reno14/), [Google’s launch announcement](https://blog.google/products-and-platforms/platforms/android/quick-share-airdrop/), [Google’s compatibility list](https://www.android.com/intl/en_us/quick-share/with-iphone/)
- AirDrop has already been reverse engineered in part. OpenDrop implements the transfer protocol, and OWL implements the Apple Wireless Direct Link (AWDL) transport on supported Linux hardware. OWL depends on low-level Wi-Fi capabilities. These projects are useful references for interoperability, but a stock Android app cannot assume it has the same radio access. [Apple’s AirDrop security overview](https://support.apple.com/guide/security/airdrop-security-sec2261183f4/web), [OpenDrop](https://github.com/seemoo-lab/opendrop), [OWL](https://github.com/seemoo-lab/owl)
- A WarpShare experiment reported a one-way transfer to iOS over shared Wi-Fi. That makes the LAN path useful for isolating the transfer protocol from direct radio discovery. Android's public Wi-Fi Aware API is another transport to investigate on phones that expose it. Its presence alone says nothing about compatibility with the iPhone’s built-in AirDrop. [WarpShare experiment](https://tim.wants.coffee/posts/airdrop-for-the-rest-of-us/), [Android Wi-Fi Aware API](https://developer.android.com/develop/connectivity/wifi/wifi-aware)

## Try the probe on a Reno14

To test the iPhone as a sender, use **Compare picker signals** on the Reno14 hotspot. Start the comparison with the picker closed, then open **Share → AirDrop** on the iPhone. Follow the [v0.6 procedure](docs/testing/picker-questions.md) for the Safari control and separate receiver experiment.

To test the iPhone as a receiver, follow these steps.

1. Open **airdroid probe** and record the Wi-Fi Aware status. The Bluetooth and local network tests work independently of Wi-Fi Aware.
2. Enable Bluetooth on both phones and use the same local network. If the Reno14 is already hosting a hotspot, connect the iPhone to it and leave the hotspot running. Set the iPhone’s AirDrop to **Everyone for 10 Minutes** and keep both phones unlocked. For tests over a hotspot, check that Android’s DNS-SD browse can receive responses on its interface.
3. In airdroid, tap **Look for AirDrop services**. The search ends after 15 seconds or when Android reports an AirDrop DNS-SD service. For a useful comparison, repeat the scan with AirDrop receiving turned off and without other AirDrop devices nearby. The probe displays only whether it saw a service. It does not identify which Apple device advertised it.
4. Tap **Bluetooth baseline v0** and allow Nearby devices if Android asks. Wait for the LAN result. Then tap **Bluetooth anonymous v3** under the same conditions. Each uses the same 15-second LAN scan after Android confirms that Bluetooth advertising started. [Comparison steps and packet layout](docs/testing/bluetooth-comparison.md)
5. Record the Reno14 model and ColorOS version, the iPhone model and iOS version, and the status for each scan. Advertising startup confirms the Android API accepted the advertisement. iPhone reception, any response over Apple Wireless Direct Link (AWDL), and transfer remain untested by a LAN miss.

Optionally check the official feature separately. From Android's share sheet, select **Quick Share** with the iPhone's AirDrop still set to **Everyone for 10 Minutes**. If the iPhone appears as a nearby recipient and shows Apple’s AirDrop acceptance prompt, that phone can already send through the official integration. For the reverse direction, open **Receive** in Quick Share and look for the Reno14 in the iPhone’s AirDrop picker. [Google’s instructions](https://www.android.com/intl/en_us/quick-share/with-iphone/)

To test the opposite Bluetooth direction, tap **Listen for AirDrop** once with the iPhone idle. Then open **Share → AirDrop** on the iPhone without selecting a recipient and repeat the scan. The scanner matches the legacy announcement header and displays the advertised version when the matching payload is complete. Peer identities, tags, and contact fields are never recorded. Android can filter some beacons for apps that do not request location access. [AirDrop discovery](https://support.apple.com/guide/security/airdrop-security-sec2261183f4/web), [Android Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)

## Probe direct Wi-Fi

Run **Scan Wi-Fi Direct** with the phones disconnected from infrastructure Wi-Fi and their Wi-Fi radios still on. This uses Android’s pre-association P2P service discovery and runs separately from the shared-LAN scans. A Wi-Fi Direct response verifies discovery only. The [AD-2 test plan](docs/testing/direct-wifi.md) compares the public APIs with AirDrop’s transports and describes the Android and Apple controls.

## Build and install

Use JDK 17 or 21, Android SDK Platform 36, and Android Build Tools 36.0.0. The app supports Android 8.0 and later. Android Studio can install the required SDK components, or set `ANDROID_HOME` to an SDK with those components installed.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

## Next milestones

1. Run the [direct Wi-Fi controls](docs/testing/direct-wifi.md) to identify the iPhone’s active transport and check whether the Reno14 can discover its service.
2. Send a small file from Android to iPhone with AirDrop set to **Everyone for 10 Minutes**. With both devices disconnected from any Wi-Fi network and both radios still enabled, verify that the iPhone shows its normal AirDrop prompt, the recipient accepts, and the transferred file matches the original.
3. Add Android receive with a local acceptance prompt and repeat both directions across several Android vendors and iOS versions. Record which phones can use each transport. Support for every Android handset is an ambition with hardware and OS limits, so publish the tested device matrix before claiming compatibility.
