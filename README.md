# R4xPad

**Virtual PlayStation-style Gamepad & Touchpad** pendamping untuk ekosistem **`R4xDesk` / `R4xCast`**. Ubah layar normal HP Android kamu menjadi controller stik PS & touchpad landscape saat **Mode DeX (`1920x1080`)** tampil di layar Laptop atau TV STB.

## Fitur Utama
- **ADB Lokal Otomatis (`127.0.0.1:5555`)** dengan RSA keypair persisten (`dadb`) — cukup izinkan sekali.
- **Auto-Detect Virtual Display Mode DeX** (`displayId != 0`) lengkap dengan picker layar manual.
- **Mode Stik PS:** D-Pad, Dual Analog Sticks, `△ ○ ✕ □`, `L1/L2/R1/R2`, `SELECT`, `START`, `HOME`, `BACK`.
- **Mode Touchpad:** navigasi gesture/swipe, tap klik, dan kirim teks ke layar DeX.
- **Ringan & Cepat:** APK hanya ~`3.3 MB`, dark UI fullscreen landscape dengan haptic feedback.

## Cara Install
1. Unduh APK terbaru dari halaman **Releases**:
   `https://github.com/raxixi/R4xPad/releases/latest`
2. Izinkan *Install from unknown sources* lalu pasang **`R4xPad-v0.1.0.apk`** di HP Android utama kamu (Android 8.0+ / API 26+).
   - Atau via ADB:
     ```bash
     adb install -r R4xPad-v0.1.0.apk
     ```

## Setup Awal
1. Aktifkan **Opsi Pengembang** → **Debugging USB** di HP Android.
2. Aktifkan mode TCP ADB lokal (`5555`) sekali (via kabel USB dari laptop atau *Wireless Debugging*):
   ```bash
   adb tcpip 5555
   ```
3. Buka **`R4xPad`** di HP → jika muncul popup **Allow USB debugging**, centang **Always allow** → **OK**.
4. Pastikan indikator di bar atas berubah menjadi **`ADB OK`**.

## Alur Pakai (Workflow)
1. **Jalankan Mode DeX** terlebih dahulu:
   - Di **Laptop:** buka **`RapScrcpy` (`R4xDesk`)** → centang **Mode DeX (1080p)** → **Mulai**.
   - Atau di **TV / STB:** buka **`R4xCast`** → pilih **Mode DeX** → **CONNECT KE TV**.
2. Buka **`R4xPad`** di layar normal HP Android.
3. Tekan tombol **`Display`** di pojok kanan atas → pilih **`DeX #<ID>`** (virtual display yang sedang aktif).
4. Mainkan game atau navigasi desktop:
   - Pilih tab **`Stik PS`** untuk bermain game dengan tombol & analog virtual.
   - Pilih tab **`Touchpad`** untuk swipe/tap desktop atau tekan **`KETIK TEKS`** untuk mengetik ke DeX.

## Ekosistem R4x
- Desktop Client: [RapScrcpy (`R4xDesk`)](https://github.com/raxixi/RapScrcpy)
- Android TV / STB Receiver: [R4xCast](https://github.com/raxixi/R4xCast)
- Virtual Controller: [R4xPad](https://github.com/raxixi/R4xPad)
- Portofolio: [raxixi.loc.cc](https://raxixi.loc.cc)
