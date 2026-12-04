# Sinyal Radar

Aplikasi Android untuk mendeteksi perangkat elektronik yang memancarkan sinyal di sekitar Anda.

## Fitur
1. **Pindai semua** — Bluetooth LE, Bluetooth klasik, jaringan Wi-Fi, dan perangkat di jaringan Wi-Fi yang sama (kamera IP, TV, printer). Diurutkan dari sinyal terkuat, lengkap dengan perkiraan jarak.
2. **Radar 3D (three.js)** — setiap jenis perangkat tampil sebagai model 3D sendiri (ponsel, laptop, headphone, jam pintar, TV, router, kamera CCTV, pelacak, printer, keyboard, IoT, mobil, dll.). Bisa diputar, dicubit untuk zoom, beralih tampilan 2D/3D, dan diketuk untuk melihat detail. Bekerja offline.
3. **Mode Pelacak "panas-dingin"** — pilih satu perangkat, lalu ikuti angka dan bunyi bip untuk menemukan letaknya.
4. **Deteksi pelacak tersembunyi** — mengenali AirTag/Find My, Samsung SmartTag, Tile, dan pelacak Google Find Hub, serta memberi peringatan jika ada pelacak yang terus berada di dekat Anda.

## Cara memasang
1. Buka halaman **Releases** repositori ini dari HP Android.
2. Unduh file `SinyalRadar-v1.0.x.apk` terbaru.
3. Buka file tersebut, izinkan pemasangan dari sumber ini bila diminta, lalu pilih **Pasang**.
4. Saat pertama dibuka, berikan izin Bluetooth, Lokasi, dan Perangkat Sekitar.

## Keterbatasan
- HP biasa hanya bisa "mendengar" Bluetooth dan Wi-Fi. Sinyal seluler, perangkat Wi-Fi di jaringan lain, dan frekuensi radio lain tidak bisa dideteksi tanpa alat tambahan (misalnya SDR).
- Jarak hanyalah perkiraan dari kuat sinyal (meleset ±1–3 meter), dan arah titik pada radar bukan arah sebenarnya.
- Android membatasi pemindaian Wi-Fi sekitar 4 kali per 2 menit.
- Pindai jaringan lokal hanya pada jaringan milik Anda sendiri.

Semua data hanya disimpan di HP selama aplikasi terbuka; tidak ada yang dikirim ke internet.

## Lisensi pihak ketiga
three.js (MIT) — lihat `app/src/main/assets/radar/lib/three-LICENSE.txt`.

## Build
APK dibangun otomatis oleh GitHub Actions setiap ada perubahan di branch `main` (lihat `.github/workflows/build.yml`).
