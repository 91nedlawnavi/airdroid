# airdroid

airdroid is an Android project for sharing files directly with the built-in AirDrop on iPhone. The target is a regular Android app that works across vendors, starting with the OPPO Reno14 5G on stock ColorOS. A successful transfer uses the usual AirDrop recipient picker and acceptance prompt on iPhone and works without an iPhone app, a shared router, or vendor-specific Quick Share support.

The first build is a device probe. It reports Wi-Fi Aware availability and checks whether Android can see any AirDrop service over local Wi-Fi. It does not transfer files yet.

## What we know

- The Reno14 5G's documented **Share to iPhone** flow uses O+ Connect on iOS. Google’s separate Quick Share integration works both ways with stock AirDrop. It launched on Pixel 10 and expanded to other phones. Google’s device list includes some OPPO Find models and does not list the Reno14 5G. [OPPO Reno14 documentation](https://www.oppo.com/ae/smartphones/series-reno/reno14/), [Google’s launch announcement](https://blog.google/products-and-platforms/platforms/android/quick-share-airdrop/), [Google’s compatibility list](https://www.android.com/intl/en_us/quick-share/with-iphone/)
- AirDrop has already been reverse engineered in part. OpenDrop implements the transfer protocol, and OWL implements the Apple Wireless Direct Link (AWDL) transport on supported Linux hardware. OWL depends on low-level Wi-Fi capabilities. These projects are useful references for interoperability, but a stock Android app cannot assume it has the same radio access. [Apple’s AirDrop security overview](https://support.apple.com/guide/security/airdrop-security-sec2261183f4/web), [OpenDrop](https://github.com/seemoo-lab/opendrop), [OWL](https://github.com/seemoo-lab/owl)
- A WarpShare experiment reported a one-way transfer to iOS over shared Wi-Fi. That makes the LAN path useful for isolating the transfer protocol from direct radio discovery. Android's public Wi-Fi Aware API is another transport to investigate on phones that expose it. Its presence alone says nothing about compatibility with the iPhone’s built-in AirDrop. [WarpShare experiment](https://tim.wants.coffee/posts/airdrop-for-the-rest-of-us/), [Android Wi-Fi Aware API](https://developer.android.com/develop/connectivity/wifi/wifi-aware)

## Try the probe on a Reno14

1. Open **airdroid probe** and record the Wi-Fi Aware status. If advertised but unavailable, turn on Wi-Fi and turn off the hotspot, then check again.
2. On a nearby iPhone and the Reno14, enable Wi-Fi and Bluetooth and join the same Wi-Fi network. Set the iPhone’s AirDrop to **Everyone for 10 Minutes**. Keep both phones unlocked.
3. In airdroid, tap **Look for AirDrop services**. The search ends after 15 seconds or when Android reports an AirDrop DNS-SD service. For a useful comparison, repeat the scan with AirDrop receiving turned off and without other AirDrop devices nearby. The probe displays only whether it saw a service. It does not identify which Apple device advertised it.
4. Record the Reno14 model and ColorOS version, the iPhone model and iOS version, and both scan results. A negative scan only says that Android did not see an AirDrop advertisement on that network during the test. It does not test Bluetooth discovery or a direct Wi-Fi connection.

Optionally check the official feature separately. From Android's share sheet, select **Quick Share** with the iPhone's AirDrop still set to **Everyone for 10 Minutes**. If the iPhone appears as a nearby recipient and shows Apple’s AirDrop acceptance prompt, that phone can already send through the official integration. For the reverse direction, open **Receive** in Quick Share and look for the Reno14 in the iPhone’s AirDrop picker. [Google’s instructions](https://www.android.com/intl/en_us/quick-share/with-iphone/)

## Build and install

Use JDK 17 or 21, Android SDK Platform 36, and Android Build Tools 36.0.0. The app supports Android 8.0 and later. Android Studio can install the required SDK components, or set `ANDROID_HOME` to an SDK with those components installed.

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

## Next milestones

1. On stock devices, validate discovery in both directions and reproduce a transfer of one small file from Android to iPhone with AirDrop set to **Everyone for 10 Minutes**. Shared Wi-Fi is a useful test condition for this step.
2. Repeat the transfer with both devices disconnected from any Wi-Fi network and both radios still enabled. Verify that the iPhone shows its normal AirDrop prompt, the recipient accepts, and the transferred file matches the original.
3. Add Android receive with a local acceptance prompt and repeat both directions across several Android vendors and iOS versions. Record which phones can use each transport. Support for every Android handset is an ambition with hardware and OS limits, so publish the tested device matrix before claiming compatibility.
