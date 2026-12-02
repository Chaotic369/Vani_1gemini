# Android 13+ Restricted Settings & Device Setup
Sideloaded APKs on Android 13, 14, and 15 have Accessibility permissions locked by default under Android's Restricted Settings protection.
## Step-by-Step Setup
 1. **Install the APK**: Sideload app-debug.apk from GitHub Actions artifacts onto your device.
 2. **Grant Runtime Permissions**: Open **Voice Assistant -> Setup & permissions** and grant Microphone, Contacts, Phone, SMS, Camera, and Notifications.
 3. **Unlock Restricted Settings (Android 13+)**:
   * Tap **Open App info** in Setup (or go to **Settings -> Apps -> Voice Assistant**).
   * Tap the **three-dot menu (⋮)** in the top-right corner.
   * Tap **Allow restricted settings** and authenticate with your fingerprint/PIN.
   * *(Note: If the ⋮ option is not visible yet, first try tapping Voice Assistant inside Accessibility settings once so Android registers the blocked attempt, then return to App info.)*
 4. **Enable Accessibility Service**:
   * Open **Settings -> Accessibility -> Installed apps -> Voice Assistant Automation**.
   * Toggle **Use Voice Assistant Automation** ON and confirm.
 5. **Enable Display Over Other Apps**:
   * In Setup, tap **Allow overlay** and grant SYSTEM_ALERT_WINDOW for the floating chat bubble and numbered tap badges.
 6. **Optional — Pair Shizuku**:
   * Install and start Shizuku via Wireless Debugging, then tap **Request Shizuku permission** in Setup to enable rootless touch injection and app force-stop.
 7. **Configure API Keys**:
   * Store provider API keys (Anthropic, xAI, Groq, Gemini, OpenAI) via the Chat Console settings dialog (ApiKeyStore). Keys are stored privately on-device in SharedPreferences and never written into git or assets.
