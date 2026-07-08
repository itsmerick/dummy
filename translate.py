import os
import re

def process_file(filepath):
    if not os.path.exists(filepath): return
    with open(filepath, 'r', encoding='utf-8') as f:
        content = f.read()
    
    # ---------------- UI STRINGS TRANSLATION ----------------
    translations = {
        '"Queued upload to Telegram cloud!"': '"Berhasil antre unggahan ke Telegram!"',
        '"New Directory"': '"Direktori Baru"',
        '"This folder is automatically backed by a secure, isolated Telegram channel created on your behalf."': '"Folder ini dicadangkan otomatis ke channel Telegram aman dan terisolasi yang dibuat untuk Anda."',
        '"Directory Name"': '"Nama Direktori"',
        '"Isolated storage container initialized"': '"Wadah penyimpanan terisolasi diinisialisasi"',
        '"Create"': '"Buat"',
        '"Cancel"': '"Batal"',
        '"Select an operation:"': '"Pilih operasi:"',
        '"Streaming download assembled perfectly! Cache path: ${localFile.name}"': '"Unduhan streaming berhasil disatukan! Path cache: ${localFile.name}"',
        '"Downloaded ${formatSize(bytes.size.toLong())} successfully!"': '"Berhasil mengunduh ${formatSize(bytes.size.toLong())}!"',
        '"Streaming connection error"': '"Kesalahan koneksi streaming"',
        '"Stream & Download"': '"Streaming & Unduh"',
        '"Move"': '"Pindahkan"',
        '"Delete"': '"Hapus"',
        '"Move File"': '"Pindah File"',
        '"Root / Saved Messages"': '"Root / Pesan Tersimpan"',
        '"TeleDrive"': '"TeleDrive (Made by rick)"',
        '"My Cloud Drive"': '"Cloud Drive Saya"',
        '"Active Transfers"': '"Transfer Aktif"',
        '"TeleDrive Settings"': '"Pengaturan TeleDrive"',
        '"Refreshing connection asynchronously..."': '"Menyegarkan koneksi secara asinkron..."',
        '"Reconnect"': '"Hubungkan Ulang"',
        '"Revoke MTProto Session"': '"Cabut Sesi MTProto"',
        '"Demonstration Mode"': '"Mode Demonstrasi"',
        '"Simulate rapid aria2c-style connection splitting without credentials."': '"Simulasikan pemisahan koneksi gaya aria2c yang cepat tanpa kredensial."',
        '"Telegram Bot Token (@BotFather)"': '"Token Bot Telegram (@BotFather)"',
        '"e.g., 123456:ABC-def..."': '"contoh, 123456:ABC-def..."',
        '"Drive / Directory Name"': '"Nama Drive / Direktori"',
        '"e.g. My Saved Messages"': '"contoh Pesan Tersimpan Saya"',
        '"Telegram Chat / Channel ID"': '"ID Obrolan / Channel Telegram"',
        '"e.g. -100123456789 or user_id"': '"contoh -100123456789 atau user_id"',
        '"Configurations updated successfully"': '"Konfigurasi berhasil diperbarui"',
        '"Save & Apply Configuration"': '"Simpan & Terapkan Konfigurasi"',
        '"Secure Logout"': '"Logout Aman"',
        '"Are you sure you want to securely wipe your Telegram Bot Token and connection credentials from local storage?"': '"Yakin ingin menghapus Token Bot Telegram dan kredensial koneksi dari penyimpanan lokal dengan aman?"',
        '"Wiped configurations and signed out successfully"': '"Berhasil menghapus konfigurasi dan keluar"',
        '"Confirm Logout"': '"Konfirmasi Keluar"',
        '"Telegram Authorization"': '"Otorisasi Telegram"',
        '"Enter your Telegram API credentials and phone number."': '"Masukkan kredensial API Telegram dan nomor telepon Anda."',
        '"Phone Number (+1...)"': '"Nomor Telepon (+62...)"',
        '"Request Code"': '"Minta Kode"',
        '"A code has been sent via Telegram. Please enter it below."': '"Kode telah dikirim melalui Telegram. Silakan masukkan di bawah."',
        '"Login Code"': '"Kode Login"',
        '"Verify Code"': '"Verifikasi Kode"',
        '"Two-Step Verification is enabled. Please enter your password."': '"Verifikasi Dua Langkah aktif. Silakan masukkan kata sandi Anda."',
        '"Password"': '"Kata Sandi"',
        '"Complete Login"': '"Selesaikan Login"'
    }
    
    for en, id_str in translations.items():
        content = content.replace(en, id_str)

    # Adding "Made by rick" below title in AppHeader
    if "val title = when (currentTab) {" in content and "Made by rick" not in content:
        # We will add Made by rick as a subtitle text
        content = content.replace('Text(\n                text = title,\n                fontSize = 22.sp,\n                fontWeight = FontWeight.Bold,\n                color = OnSurfaceText\n            )', 
            'Text(\n                text = title,\n                fontSize = 22.sp,\n                fontWeight = FontWeight.Bold,\n                color = OnSurfaceText\n            )\n            Text("Made by rick", fontSize = 12.sp, color = OnSurfaceText.copy(alpha = 0.6f))')

    # Comment Translation (Heuristic for C++ and Kotlin)
    comment_translations = {
        "// Branchless state query: active, completed, and failed are all 0": "// Query status tanpa cabang (branchless): aktif, selesai, dan gagal bernilai 0",
        "// We use a flat Struct-of-Arrays (SoA) layout here for maximum cache locality": "// Kita menggunakan tata letak Struct-of-Arrays (SoA) datar untuk lokalitas cache maksimum",
        "// Instead of allocating a Java object for every segment, we write directly to a pre-allocated DirectByteBuffer": "// Daripada mengalokasikan objek Java untuk setiap segmen, kita menulis langsung ke DirectByteBuffer yang sudah dialokasikan sebelumnya",
        "// Launch 8 concurrent segment-upload simulator workers": "// Jalankan 8 pekerja simulator unggahan segmen konkuren",
        "// 3 Concurrent Network Workers pulling segment payloads from C++ queue using flat array": "// 3 Pekerja Jaringan Konkuren mengambil muatan segmen dari antrean C++ menggunakan array datar",
        "// Pre-allocate a 40-byte direct ByteBuffer (5 Longs * 8 bytes) for this worker thread to fetch segment jobs": "// Pra-alokasi ByteBuffer langsung 40-byte (5 Long * 8 byte) untuk thread pekerja ini mengambil tugas segmen",
        "// completely avoiding any SegmentJob object allocation and array marshalling during JNI call!": "// sepenuhnya menghindari alokasi objek SegmentJob dan array marshalling selama panggilan JNI!",
        "// Free the memory of native session allocation": "// Bebaskan memori alokasi sesi native (mencegah memory leak)",
        "// Final persist of completed file state with joined telegram file ids": "// Simpan status akhir file yang selesai beserta ID file telegram gabungan",
        "// Poll progress state from the C++ JNI core using flat parameter passing": "// Ambil polling status progres dari core C++ JNI menggunakan passing parameter datar (DirectByteBuffer)",
        "// Main Tab Content": "// Konten Tab Utama",
        "// Status Row mimicking the Tailwind template status indicator": "// Baris Status meniru indikator status template",
        "// Modal state for creating folders": "// State modal untuk membuat folder",
        "// Dynamic Header based on active tab": "// Header Dinamis berdasarkan tab aktif",
        "// Ensure final state is correctly persisted": "// Pastikan status akhir disimpan dengan benar",
        "// Guarantee C++ native memory deallocation": "// Pastikan dealokasi memori native C++ dilakukan dengan benar",
    }
    for en, id_str in comment_translations.items():
        content = content.replace(en, id_str)

    with open(filepath, 'w', encoding='utf-8') as f:
        f.write(content)

base_dir = "app/src/main"
for root, dirs, files in os.walk(base_dir):
    for f in files:
        if f.endswith(".kt") or f.endswith(".cpp") or f.endswith(".xml"):
            process_file(os.path.join(root, f))

print("Translation done.")
