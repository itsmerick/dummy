import os

def process_file(filepath):
    if not os.path.exists(filepath): return
    with open(filepath, 'r', encoding='utf-8') as f:
        content = f.read()
    
    translations = {
        '"Empty Directory"': '"Direktori Kosong"',
        '"Add files via the + button"': '"Tambah file melalui tombol +"',
        '"No Active Transfers"': '"Tidak Ada Transfer Aktif"',
        '"Uploads and downloads will appear here"': '"Unggahan dan unduhan akan muncul di sini"',
        '"Disconnecting will wipe your login data."': '"Memutuskan koneksi akan menghapus data login Anda."',
        '"Connection Status"': '"Status Koneksi"',
        '"Storage Container"': '"Wadah Penyimpanan"',
        '"Target Chat / Channel ID"': '"ID Obrolan / Channel Target"',
        '"API Credentials"': '"Kredensial API"',
        '"Save & Connect"': '"Simpan & Hubungkan"',
        '"Upload File"': '"Unggah File"',
        '"Size:"': '"Ukuran:"',
        '"Type:"': '"Tipe:"',
        '"Speed:"': '"Kecepatan:"',
        '"Status:"': '"Status:"',
        '"UPLOADING"': '"MENGUNGGAH"',
        '"DOWNLOADING"': '"MENGUNDUH"',
        '"COMPLETED"': '"SELESAI"',
        '"FAILED"': '"GAGAL"',
        '"QUEUED"': '"DIANTREKAN"',
        '"Create Folder"': '"Buat Folder"',
        '"API ID"': '"API ID"',
        '"API Hash"': '"API Hash"',
        '"Enter login details"': '"Masukkan detail login"',
        '"Authenticate to Telegram"': '"Otentikasi ke Telegram"',
        '"Storage Configurations"': '"Konfigurasi Penyimpanan"',
        '"Sign Out"': '"Keluar"',
        '"Settings"': '"Pengaturan"',
        '"Transfers"': '"Transfer"',
        '"Files"': '"File"',
        '"My Application"': '"TeleDrive (Made by rick)"',
        '"app_name"': '"app_name"', # No change
        '"Made by rick"': '"Made by rick"'
    }
    
    for en, id_str in translations.items():
        content = content.replace(en, id_str)

    # Adding C++ specific comments
    content = content.replace("/**", "/*")
    content = content.replace("///", "//")
    
    with open(filepath, 'w', encoding='utf-8') as f:
        f.write(content)

base_dir = "app/src/main"
for root, dirs, files in os.walk(base_dir):
    for f in files:
        if f.endswith(".kt") or f.endswith(".cpp") or f.endswith(".xml"):
            process_file(os.path.join(root, f))

print("Translation 2 done.")
