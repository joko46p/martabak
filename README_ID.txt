PROYEK ANDROID MARTABAK BANGKA BANYUANYAR 94
Integrasi Bluetooth Classic SPP + ESC/POS (58 mm)

ISI
- Proyek Android Studio (Kotlin)
- Aplikasi kasir HTML yang diberikan pengguna
- Aset QRIS
- Tombol Hubungkan Printer Bluetooth pada menu Pengaturan
- Cetak struk melalui Bluetooth SPP dengan perintah ESC/POS dasar

CARA MEMBUKA
1. Ekstrak ZIP.
2. Buka folder MBB94_Android_Bluetooth_Project melalui Android Studio.
3. Tunggu Gradle Sync.
4. Hubungkan perangkat Android atau gunakan Build > Build APK(s).
5. Pasang APK hasil build dan izinkan akses perangkat Bluetooth.
6. Pasangkan printer terlebih dahulu melalui Settings Android.
7. Buka menu Pengaturan aplikasi lalu tekan Hubungkan Printer Bluetooth.
8. Pilih perangkat printer (misalnya "Bluetooth printer"), lalu coba cetak nota.

CATATAN PENTING
- Ini adalah proyek sumber Android Studio, bukan APK siap pasang.
- Integrasi ini mencoba Bluetooth Classic SPP standar (UUID Serial Port Profile). Jika printer memakai BLE atau profil/protokol vendor khusus, koneksi perlu disesuaikan.
- Data aplikasi dalam WebView memiliki penyimpanan lokal terpisah dari Chrome. Ekspor backup dari aplikasi Chrome dan siapkan mekanisme impor sebelum migrasi data; jangan menghapus data Chrome.
- Cetak struk dikirim sebagai teks ESC/POS dasar. Encoding karakter Indonesia dan lebar kolom mungkin perlu penyesuaian setelah tes pada printer nyata.
- QRIS dan menu disertakan dari arsip sumber yang diberikan.
