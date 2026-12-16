# Offline command languages

These 30 languages add two commands to the built-in English and Chinese grammar. You can open a supported Android destination or stop the current task. No translation service, model download or API key is needed.

Type one complete phrase. The examples below are covered by [parser tests](../src/test/kotlin/dev/freedive/MultilingualRequestsTest.kt). For voice input, try the device default with a matching offline speech pack. Your phone's recognizer determines which languages work. Interface translations are separate.

| Language | Camera | Wi-Fi settings | Stop |
| --- | --- | --- | --- |
| Arabic | افتح الكاميرا | افتح إعدادات الواي فاي | توقف |
| Bengali | ক্যামেরা খোলো | ওয়াইফাই সেটিংস খুলুন | থামো |
| Czech | Otevři fotoaparát | Otevři nastavení Wi-Fi | Zastav |
| German | Öffne die Kamera | Öffne die WLAN-Einstellungen | Abbrechen |
| Greek | Άνοιξε την κάμερα | Άνοιξε τις ρυθμίσεις Wi-Fi | Σταμάτα |
| Spanish | Abre la cámara | Abre los ajustes de Wi-Fi | Detente |
| Persian | دوربین را باز کن | تنظیمات وای فای را باز کن | توقف |
| Finnish | Avaa kamera | Avaa Wi-Fi-asetukset | Peruuta |
| Filipino | Buksan ang camera | Buksan ang mga setting ng Wi-Fi | Itigil |
| French | Ouvre l’appareil photo | Ouvre les paramètres Wi-Fi | Arrête |
| Hebrew | פתח את המצלמה | פתח את הגדרות ה-Wi-Fi | עצור |
| Hindi | कैमरा खोलो | वाई-फ़ाई सेटिंग्स खोलें | रुको |
| Indonesian | Buka kamera | Buka pengaturan Wi-Fi | Batalkan |
| Italian | Apri la fotocamera | Apri le impostazioni Wi-Fi | Annulla |
| Japanese | カメラを開いて | Wi-Fi設定を開いてください | 停止して |
| Korean | 카메라를 열어 줘 | Wi-Fi 설정을 열어 | 멈춰 |
| Marathi | कॅमेरा उघड | वायफाय सेटिंग्ज उघडा | थांब |
| Malay | Buka kamera | Buka tetapan Wi-Fi | Batal |
| Polish | Otwórz aparat | Otwórz ustawienia Wi-Fi | Anuluj |
| Portuguese | Abra a câmera | Abra as configurações de Wi-Fi | Cancelar |
| Romanian | Deschide camera | Deschide setările Wi-Fi | Oprește |
| Russian | Открой камеру | Открой настройки Wi-Fi | Отмена |
| Swedish | Öppna kameran | Öppna Wi-Fi-inställningar | Avbryt |
| Swahili | Fungua kamera | Fungua mipangilio ya Wi-Fi | Acha |
| Tamil | கேமராவைத் திற | வைஃபை அமைப்புகளைத் திற | நிறுத்து |
| Thai | เปิดกล้อง | เปิดการตั้งค่า Wi-Fi | หยุด |
| Turkish | Kamerayı aç | Wi-Fi ayarlarını aç | Dur |
| Ukrainian | Відкрий камеру | Відкрий налаштування Wi-Fi | Зупинись |
| Urdu | کیمرہ کھولو | وائی فائی کی ترتیبات کھولیں | رکو |
| Vietnamese | Mở máy ảnh | Mở cài đặt Wi-Fi | Dừng lại |

## What opens

Each language has phrases for 22 [destinations](../src/main/kotlin/dev/freedive/MultilingualRequests.kt). Android must have an app or settings page that can handle the request. Files requires Android 10 or later.

- Apps include Camera, Calculator, Maps, Browser, Alarms, Calendar, Contacts, Files, Gallery and Music.
- Settings pages include the main Settings screen, Wi-Fi, Bluetooth, Display, Sound, Battery Saver, Apps, Network, Storage, Language, Date and Time, and Accessibility.

Opening a settings page leaves the setting unchanged. Opening Camera leaves taking a photo to you.

The matcher accepts listed phrases with common variations in capitalization, spacing and final punctuation. It keeps accents and matches the whole request. For example, “No abras la cámara” and “Abre la cámara y el navegador” do not launch Camera. These phrases cover a limited vocabulary. This matcher cannot translate arbitrary app names, plan tasks or interpret additional instructions.
