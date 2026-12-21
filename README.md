# BIMFAT STORE

Aplikasi Android pencatatan utang-piutang berbasis offline-first.

## Fondasi yang sudah dibuat
- Proyek Android native Kotlin + Jetpack Compose.
- Database lokal Room/SQLite untuk menyimpan transaksi pada perangkat.
- Form transaksi: uang diberikan atau uang diterima, nama pelanggan, nominal, dan catatan.
- Riwayat transaksi diurutkan dari yang terbaru.
- Data lokal tidak dihapus ketika aplikasi ditutup; belum ada mekanisme logout yang menghapus data.
- GitHub Actions untuk membangun APK debug dan mengunggahnya sebagai artifact ketika workflow berhasil.

## Rencana pengembangan berikutnya
- Dashboard saldo utang saya dan utang pelanggan, pelanggan, jatuh tempo, dan keterlambatan.
- Profil pelanggan dan detail riwayat per pelanggan.
- Filter tanggal/tahun dan laporan PDF serta XLSX.
- Backup terenkripsi dan restore dengan validasi integritas serta pencegahan duplikasi.
- Pengujian migrasi database dan beban hingga 100.000 transaksi.

## Keamanan dan batasan
- Jangan memasukkan data pelanggan/utang nyata ke repository.
- Jangan menyimpan password Gmail, OAuth secret, atau signing keystore di source code.
- Database saat ini tersimpan lokal pada satu perangkat. Backup Gmail dan pemindahan data belum diimplementasikan.
- Belum ada APK rilis/produksi. APK debug baru tersedia setelah workflow build berhasil.

## Build
Workflow GitHub Actions menjalankan `gradle :app:assembleDebug`. Hasil APK debug diunggah sebagai artifact bernama `BIMFAT-STORE-debug`.
