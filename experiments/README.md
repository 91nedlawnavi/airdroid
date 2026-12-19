# AirDrop transport experiments

The stock Android probe can hear an AirDrop Bluetooth announcement. Reaching a recipient’s AirDrop service requires a network path as well. These experiments test individual parts of that path. Run the commands from the repository root.

## Local network receiver

Can a stock iPhone initiate a connection when an Android app announces a receiver on the existing hotspot? The [receiver test app](lan-receiver/src/main/java/dev/airdroid/probe/reverse/ReceiverActivity.java) uses Android 16 and the same SDK and Gradle versions as the [main probe](../README.md#build-and-install).

```sh
./gradlew -p experiments/lan-receiver assembleDebug
adb install -r experiments/lan-receiver/build/outputs/apk/debug/airdrop-lan-receiver-test-debug.apk
```

1. Connect the iPhone to the Android phone’s existing hotspot. Stop any synthetic service publisher and let its records expire.
2. Open **AirDrop LAN receiver test** on Android and **Share → AirDrop** on the iPhone. Tap **Start receiver test** on Android and keep both apps visible. Record the displayed port, registration status and outcome. Android’s `dumpsys servicediscovery` can confirm the interface used.
3. Close the iPhone picker. Tap **Start receiver test** again. In Safari on the iPhone, open `http://<hotspot-router-address>:<displayed-port>/`. Find the router address in the iPhone’s Wi-Fi network details. The app closes the first TCP connection immediately, so Safari can report a page load error. Read the connection result on Android.

The diagnostic opens TCP port 8770 if available, otherwise an assigned port. It publishes a fresh 12-digit hexadecimal instance of `_airdrop._tcp` with test TXT value `flags=137` using Android’s DNS-SD implementation. The TCP listener and advertisement stop after the first connection, a manual stop, loss of foreground or 60 seconds. It reads no application data and records no peer address. This test ends before TLS, AirDrop discovery requests, recipient listing or file acceptance. [Owly service record specification](https://github.com/t4t5/owly/blob/b611c3024924cf9fa20a048dfeaaafd3ce1e39c2/docs/SPEC.md#5-discovery-layer-mdns--dns-sd)

On December 18, 2026 UTC, the OPPO Reno14 5G registered the service on hotspot interface `ap0`, port 8770. No TCP connection arrived while the iPhone 13 mini’s picker was open for the 60-second run. The second run accepted a connection 30.5 seconds after starting, during the manual Safari check. The elapsed time includes the operator entering the address. The browser control tests TCP reachability. It leaves iOS service discovery and AirDrop compatibility unresolved. [Full phone test log](../docs/testing/bluetooth-comparison.md#reno14-and-iphone-13-mini-test-log)

### Staged replies on the Reno hotspot

The second button, **Answer picker in stages**, runs a separate mDNS experiment on `ap0`. It answers a browse with a PTR record pointing to this run’s random service ID. It only answers instance questions for that ID. The TXT record carries `flags=137` and the SRV record gives the listener’s host and port. A request for this run’s hostname gets the private IPv4 and link-local IPv6 records available on `ap0`.

| Setting | Reply to a TXT question | What this tests |
| --- | --- | --- |
| **Answer TXT and SRV separately** (default) | TXT alone | Will the sender ask for the endpoint? A separate SRV question gets the SRV record. An ANY question gets both records. |
| Both boxes unchecked | TXT and SRV | Will the sender ask for the hostname’s addresses? |
| **Include addresses with service details** | TXT and SRV with the addresses in the additional section | Will the sender connect when all records are supplied? |

1. Close the iPhone picker completely. Leave the phones unlocked on the Reno hotspot. Tap **Answer picker in stages**, then open **Share → AirDrop** on the iPhone. Leave it open without selecting a recipient. Keep Safari closed.
2. Record the IPv4 and IPv6 rows, the listener outcome and the checkbox state. Wait for the run to end and close the picker. Repeat with each setting in the table. Each run has a fresh service ID and host label.
3. For a separate control, keep the picker closed, start a new run and enter the displayed `http://…local:8770/` address in iPhone Safari before the timer expires. Use the displayed port if different. Look for a hostname question and an accepted TCP connection. The app closes the socket immediately, so Safari may show an error.

The receiver sends multicast replies at most once per record group per second per address family. It stops on the first TCP connection, manual stop, backgrounding or 90 seconds. Records expire after 10 seconds. This is a diagnostic subset of mDNS with no general service registry, conflict handling or file transfer. **Sent** counts successful local sends. Only a matching question for the new instance or hostname provides evidence of a peer learning it. A cached SRV or address record can remove the need for a follow-up question. No contact information, request body or peer identity is stored. [Hardware results and interpretation](../docs/testing/picker-questions.md#staged-receiver-results)

## ESP32-C5 USB bridge

An external radio could supply Apple Wireless Direct Link (AWDL) while the Android app uses USB host mode. The Reno14 CPH2737 reports `android.hardware.usb.host` and OPPO lists USB OTG support. Physical adapter compatibility still needs testing. [OPPO specifications](https://www.oppo.com/ae/smartphones/series-reno/reno14/specs/) · [Android USB host API](https://developer.android.com/develop/connectivity/usb/host)

Run the offline check with Python 3, JDK 21 and a C++20 compiler available as `g++`.

```sh
python3 experiments/esp32-c5/verify.py
```

The [Java fixture](esp32-c5/BridgeFixture.java) produces seven USB protocol v2 frames for a synthetic 8,193-byte file. The [C++ harness](esp32-c5/decode.cpp) feeds 64-byte chunks to the firmware decoder. It verifies the two HELLO payloads, send request, three data frames, file contents and checksum. The firmware then builds an AirDrop `/Ask` binary property list. Python checks the name, size and sender, then repeats the decode with a flipped bit. Both the valid stream and rejection of the corrupt frame passed. A physical USB session, flow control, radio exchange and transfer to an iPhone remain untested.

The four files in [upstream](esp32-c5/upstream) are unchanged copies of the frame and send codecs from Curtion’s v0.0.6 release. The directory includes the project’s MIT license. [Pinned sources](https://github.com/Curtion/esp32-airdrop/tree/fbd34ee698730a3b73a95ea89377de34869be11e/main) · [USB protocol](https://github.com/Curtion/esp32-airdrop/blob/fbd34ee698730a3b73a95ea89377de34869be11e/docs/protocol.md)

The generated `/Ask` omits `SenderRecordData`. Two hardware projects report that including an empty data field affected whether an iPhone displayed an offer in Everyone mode. A live comparison should check the native prompt and require the recipient’s acceptance. [C5 AirDrop measurements](https://github.com/mvoss96/c5-airdrop/blob/main/docs/lessons.md#L362) · [ESP32Drop sender notes](https://github.com/s-iwaki-d/ESP32Drop/blob/92bdc1221924ca522f3ccbebbd9353612ce5b2d7/ESP32Drop/src/airdrop/ad_send.cpp#L556)

## Other open-source leads

| Project | Relevance to the stock Reno14 |
| --- | --- |
| [Owly](https://github.com/t4t5/owly) | Documents the anonymous version 3 Bluetooth advertisement used by v0.5 and provides Linux AWDL and AirDrop implementations. The Android app still needs an accessible radio backend. |
| [Universal AirDrop](https://github.com/Hritish-Narayanan/Airdrop-Reverse-Engineering/blob/73cacd6e9f9da417ebe1bd7b9cf3a16b8403434f/docs/COMPATIBILITY_MATRIX.md#L27) | Uses LAN and hotspot discovery. Its test log describes a Mac running the project’s CLI, and its matrix lists physical iPhone testing as pending. |
| [Qualcomm AirDrop](https://github.com/Th0rgal/qualcomm-airdrop) and [MT6991 AirDrop](https://github.com/Anton7444/MT6991-Airdrop) | Report Android interoperability with root and device-specific drivers. The Reno14 uses a different MediaTek platform. [OPPO Reno14 Android 16 kernel sources](https://github.com/oppo-source/android_kernel_modules_and_devicetree_oppo_mt6897/tree/oppo/mt6897_b_16.0.0_reno14) |
| [NekoDrop](https://github.com/zheznanohana/nekodrop/blob/810df577c90dfe18a928b773f93efee9283067b9/docs/readme/README.en.md#L65) | Documents an OPPO Share to AirDrop relay through a Windows computer with compatible Wi-Fi hardware. The OPPO integration is experimental. |
