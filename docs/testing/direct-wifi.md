# AD-2 · Direct Wi-Fi discovery

The v0.3 Reno14 captured the iPhone’s legacy AirDrop BLE announcement when its picker opened. That establishes reception of a discovery signal. The two v0.3 AirDrop DNS-SD scans ran over shared Wi-Fi. Android reported that the Reno supported Wi-Fi Direct and did not expose Wi-Fi Aware. See the [v0.3 hardware log](reno14-iphone13-mini.md).

## AirDrop and Android’s public interfaces

| Layer or transport | Evidence and implications for this probe |
| --- | --- |
| AirDrop discovery and transfer | Apple describes a BLE announcement from the sender, a peer-to-peer Wi-Fi response from eligible receivers, and TLS for the transfer. Independent AWDL research describes vendor-specific 802.11 action and data frames, peer synchronization, and channel scheduling. OpenDrop browses for `_airdrop._tcp.local.` and uses scoped IPv6 on the AWDL link. A BLE match reveals neither an IP endpoint nor the Wi-Fi transport selected by this iPhone’s iOS build. [Apple Platform Security](https://support.apple.com/guide/security/airdrop-security-sec2261183f4/web), [AWDL measurements](https://arxiv.org/abs/1808.03156), [OpenDrop client](https://github.com/seemoo-lab/opendrop/blob/master/opendrop/client.py), [OpenDrop configuration](https://github.com/seemoo-lab/opendrop/blob/master/opendrop/config.py) |
| Android network service discovery | `NsdManager` can browse DNS-SD over IP on an available network. The v0.3 tests used the shared LAN. Browsing for the AirDrop service name does not create a network interface or start the AWDL link. [Android network service discovery](https://developer.android.com/develop/connectivity/wifi/use-nsd) |
| Android Wi-Fi Direct | `WifiP2pManager` exposes Wi-Fi P2P peer discovery, pre-association service queries, and group formation. P2P DNS-SD queries use Wi-Fi Direct service discovery, so they can receive responses before an IP group exists. The protocol is distinct from mDNS packets carried over AWDL and has no public AWDL mode. The Reno14 exposes this API, so v0.4 tests whether the iPhone also answers the Wi-Fi Direct query in an AirDrop session. [Android Wi-Fi Direct](https://developer.android.com/develop/connectivity/wifi/wifi-direct), [P2P service discovery](https://developer.android.com/develop/connectivity/wifi/nsd-wifi-direct) |
| Android and iOS Wi-Fi Aware | Android uses NAN publish/subscribe and an Aware data path. The Reno14 reports no Aware feature, so an app cannot select that transport here. Apple’s public Wi-Fi Aware framework exposes paired-device connections to apps. Its presence on an iPhone does not supply the built-in AirDrop picker’s discovery or pairing protocol to Android. [Android Wi-Fi Aware](https://developer.android.com/develop/connectivity/wifi/wifi-aware), [Apple Wi-Fi Aware](https://developer.apple.com/documentation/WiFiAware/Connecting-paired-devices) |
| Google Quick Share | Google documents AirDrop interoperability on supported models. This demonstrates that some Android software can interoperate, but the announcement does not identify a public Android API that an independent app can invoke to reproduce the direct link. [Google’s implementation announcement](https://blog.google/security/android-quick-share-support-for-airdrop-security/), [Device list](https://www.android.com/quick-share/with-iphone/) |

For the documented AWDL path, the missing capability is an app-accessible AWDL interface with peer discovery and an IPv6 path to the iPhone, or supported Wi-Fi radio controls to implement AWDL. OWL uses low-level frame access and channel control on compatible hardware and presents an IPv6 interface. Android’s documented Wi-Fi Direct, Aware, and NSD app APIs expose no equivalent AWDL link. This is an API boundary on stock Android. The available evidence does not identify the direct transport this iPhone will use in every session or exclude other transports on supported devices. [OWL setup and hardware requirements](https://github.com/seemoo-lab/owl)

## Reproduce on the Reno14

1. [Install probe v0.4](../../README.md#build-and-install). On both phones, disconnect from infrastructure Wi-Fi and prevent automatic reconnection for the run. Keep both Wi-Fi radios and Bluetooth on. Turn personal hotspots off. Verify that neither phone has joined a network immediately before and after each run. On the Reno14, `adb shell cmd wifi status` should show Wi-Fi enabled and disconnected. Record the iOS version, Android and ColorOS versions, AirDrop setting, and whether the iPhone’s picker is open. Enable Location on the Reno14. Grant **Nearby devices** on Android 13 or later, or **Precise location** on older Android versions.
2. **Idle control.** Keep the nearby unlocked iPhone idle with AirDrop receiving off. On the Reno14 tap **Scan Wi-Fi Direct** and wait for a terminal result. The probe allows up to five seconds for each startup callback, then listens for up to 25 seconds. Startup errors and missing startup callbacks are inconclusive.
3. **AirDrop comparison.** Enable **Everyone for 10 Minutes** and repeat with the iPhone unlocked and on its AirDrop picker after opening **Share → AirDrop** for a small local item. Run another scan with the picker closed and the iPhone ready to receive. If a Mac is available, repeat during the known-good exchange below. Record each condition separately. Keep other potential AirDrop senders and the Android publisher away during the two-phone runs.
4. **Android positive control.** On a second stock Android phone with Wi-Fi Direct and v0.4 installed, tap **Publish Android control**. Keep it in the foreground while it publishes for up to 60 seconds. Once it reports publication, run **Scan Wi-Fi Direct** on the Reno14. The reserved instance uses the same P2P query type, so **Found the Android control over Wi-Fi Direct** verifies the local test path without a router. After publication ends, repeat with the second phone idle to check that the response disappears.
5. Archive the terminal messages. A response came from the Wi-Fi Direct API. The probe does not validate the peer’s identity, form a group, open a socket, publish a LAN service, or advertise to the iPhone over Bluetooth. A timeout after successful startup means no matching P2P response arrived in that window. It cannot rule out AWDL, NAN, or an iPhone that never published during the run. An Android control match validates service discovery only. A direct AirDrop link would require a confirmed path to the iPhone’s service on the direct interface with no infrastructure connection, followed by a successful application handshake.

## Known-good AirDrop control

Use a Mac with working built-in AirDrop and the same iPhone 13 mini. Use a small local file and record the macOS and iOS versions. Disconnect both from infrastructure Wi-Fi, leave Wi-Fi and Bluetooth on, disable hotspots, and use **Everyone for 10 Minutes** on both devices. Verify there is no Wi-Fi association before and after. Keep the two devices near each other.

1. On the Mac, check that `ifconfig awdl0` reports an interface. Start the following capture and record an idle interval before opening the AirDrop picker. Keep the capture local and report interface, timestamps, service type, and whether an IPv6 session coincided with the transfer. Omit peer identities and addresses.
   ```sh
   sudo tcpdump -ni awdl0 -vv 'udp port 5353 or (ip6 and tcp)'
   ```
2. In Finder, choose **AirDrop** and send the file to the iPhone. Accept the native prompt and verify the file. Repeat in the other direction with the iPhone’s picker. Stop the capture after the transfers. Look for `_airdrop._tcp.local.` over mDNS and IPv6 traffic correlated with the acceptance and transfer on `awdl0`. If needed, have the Reno scan during a repeat of the working exchange to verify it ran while the iPhone was actively using AirDrop.
3. A successful transfer with the correlated traffic on `awdl0` establishes AWDL for that exchange. An Android positive control alongside a P2P no-match during a working exchange supports the public-API mismatch for the tested conditions. A successful Apple exchange without a usable `awdl0` trace leaves the specific transport unclassified. Repeat the capture with verified interface coverage before drawing a transport conclusion. A failed Apple transfer leaves the AirDrop control inconclusive.

## v0.4 validation

### Real hardware

The cloud ADB client reached the stock Reno14 CPH2737 (Android 16, ColorOS 16.1.0) over the loopback SSH forward to a USB-connected laptop. Android reported `android.hardware.wifi.direct=true` and `android.hardware.wifi.aware=false`. The existing probe used a different debug signing key, so this run used the same v0.4 source with a temporary side-by-side application ID, `dev.airdroid.probe.ad2`, and label **airdroid probe AD-2**.

Both phones were disconnected from Wi-Fi networks with their radios enabled, as confirmed by the operator. ADB independently confirmed the Reno14 was disconnected with Wi-Fi enabled. Location and Bluetooth were enabled on the Reno14 for the run. The user set AirDrop on the iPhone 13 mini to **Everyone for 10 Minutes**. The iOS version was not recorded.

| Run | Observed result |
| --- | --- |
| iPhone ready to receive, Wi-Fi Direct scan on Reno14 | Android granted Nearby devices, the scan started, and the probe reported **No AirDrop service response over Wi-Fi Direct in 25 seconds.** |
| iPhone AirDrop picker open, Wi-Fi Direct scan on Reno14 | Android confirmed discovery startup. **No AirDrop service response over Wi-Fi Direct in 25 seconds.** The Reno14 remained off infrastructure Wi-Fi before and after the run. |
| iPhone idle with AirDrop set to Receiving Off, Wi-Fi Direct scan on Reno14 | Android confirmed discovery startup. **No AirDrop service response over Wi-Fi Direct in 25 seconds.** The Reno14 remained off infrastructure Wi-Fi before and after the run. |
| Publish the Android control on the Reno14 | Android confirmed registration and listening. Leaving the app stopped the run, and a later scan could start. A second Android phone did not check receipt. |

The Apple-to-Apple control and packet capture were not run. These scans record an absence of AirDrop service responses through the public Wi-Fi Direct API in the tested conditions. No direct link or file transfer was verified.

### Build and static checks

`:app:assembleDebug` and `:app:lintDebug` passed with Gradle 8.13, JDK 21, SDK Platform 36, and Build Tools 36.0.0. Debug APK signature verification passed. Lint reported zero errors and seven warnings about attributes ignored on older Android versions and the default app icon.
